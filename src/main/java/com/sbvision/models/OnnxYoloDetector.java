package com.sbvision.models;

import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Rect;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YOLO object detector running on ONNX Runtime (CPU). Supports Ultralytics YOLOv8/v11 exports
 * (output [1, 4+nc, N]) and YOLOv5 exports ([1, N, 5+nc]). OrtSession.run is thread-safe.
 */
public final class OnnxYoloDetector implements ObjectDetector {
    private static final Logger LOG = LoggerFactory.getLogger(OnnxYoloDetector.class);
    private static final Pattern NAMES = Pattern.compile("(\\d+)\\s*:\\s*['\"]([^'\"]*)['\"]");
    private static final Pattern IMGSZ = Pattern.compile("\\[?\\s*(\\d+)\\s*,\\s*(\\d+)\\s*]?");

    private final OrtEnvironment env;
    private final OrtSession session;
    private final String inputName;
    private final int inputW, inputH;
    private final List<String> labels;
    private final String format;
    private final float confThreshold;
    private final double iouThreshold;
    private final String description;

    public OnnxYoloDetector(Path modelPath, ModelMetadata meta, float confThreshold, double iouThreshold, int threads)
            throws ModelLoadException {
        if (!Files.isRegularFile(modelPath)) throw new ModelLoadException("Model file not found: " + modelPath);
        this.confThreshold = confThreshold;
        this.iouThreshold = iouThreshold;
        try {
            env = OrtEnvironment.getEnvironment();
            OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
            opts.setIntraOpNumThreads(Math.max(1, threads));
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            session = env.createSession(modelPath.toString(), opts);
        } catch (OrtException | RuntimeException e) {
            throw new ModelLoadException("ONNX Runtime could not load " + modelPath + ": " + e.getMessage(), e);
        }
        try {
            if (session.getInputNames().size() != 1) throw new ModelLoadException("Expected a single image input");
            inputName = session.getInputNames().iterator().next();
            NodeInfo in = session.getInputInfo().get(inputName);
            if (!(in.getInfo() instanceof TensorInfo ti) || ti.getShape().length != 4) {
                throw new ModelLoadException("Model input must be a 4-D NCHW tensor");
            }
            long[] shape = ti.getShape();
            Map<String, String> custom = session.getMetadata().getCustomMetadata();
            ModelMetadata m = meta != null ? meta : new ModelMetadata();
            int w = shape[3] > 0 ? (int) shape[3] : m.inputWidth;
            int h = shape[2] > 0 ? (int) shape[2] : m.inputHeight;
            if (shape[3] <= 0 && custom.containsKey("imgsz")) {
                Matcher mm = IMGSZ.matcher(custom.get("imgsz"));
                if (mm.find()) { h = Integer.parseInt(mm.group(1)); w = Integer.parseInt(mm.group(2)); }
            }
            inputW = w;
            inputH = h;
            List<String> lbl = new ArrayList<>(m.labels);
            if (lbl.isEmpty() && custom.containsKey("names")) lbl = parseNames(custom.get("names"));
            if (lbl.isEmpty()) {
                throw new ModelLoadException("No class labels: provide " + modelPath.getFileName()
                        + ".json with a \"labels\" array (or export with Ultralytics, which embeds them)");
            }
            labels = List.copyOf(lbl);
            format = m.format == null ? "yolov8" : m.format;
            description = (m.name != null ? m.name : modelPath.getFileName().toString()) + " v" + m.version
                    + " (" + format + ", " + inputW + "x" + inputH + ", " + labels.size() + " classes)";
            LOG.info("Loaded detector {}", description);
        } catch (OrtException e) {
            close();
            throw new ModelLoadException("Cannot inspect model " + modelPath + ": " + e.getMessage(), e);
        } catch (ModelLoadException e) {
            close();
            throw e;
        }
    }

    static List<String> parseNames(String names) {
        TreeMap<Integer, String> map = new TreeMap<>();
        Matcher m = NAMES.matcher(names);
        while (m.find()) map.put(Integer.parseInt(m.group(1)), m.group(2));
        List<String> out = new ArrayList<>();
        for (int i = 0; i <= (map.isEmpty() ? -1 : map.lastKey()); i++) out.add(map.getOrDefault(i, "class_" + i));
        return out;
    }

    @Override
    public List<Detection> detect(Mat bgr) {
        YoloDecoder.Letterbox lb = letterboxParams(bgr.cols(), bgr.rows());
        float[] chw = preprocess(bgr, lb);
        long[] shape = {1, 3, inputH, inputW};
        try (OnnxTensor input = OnnxTensor.createTensor(env, FloatBuffer.wrap(chw), shape);
             OrtSession.Result res = session.run(Map.of(inputName, input))) {
            Object value = res.get(0).getValue();
            if (!(value instanceof float[][][] out3)) {
                throw new IllegalStateException("Unexpected output type " + value.getClass().getSimpleName());
            }
            float[][] out = out3[0];
            List<Detection> raw;
            if ("yolov5".equalsIgnoreCase(format)) {
                raw = YoloDecoder.decodeV5(out, labels, confThreshold, lb, bgr.cols(), bgr.rows());
            } else {
                boolean transposed = isTransposed(out, labels.size());
                raw = YoloDecoder.decodeV8(out, transposed, labels, confThreshold, lb, bgr.cols(), bgr.rows());
            }
            return YoloDecoder.nms(raw, iouThreshold, 300);
        } catch (OrtException e) {
            throw new IllegalStateException("Inference failed: " + e.getMessage(), e);
        }
    }

    /** [4+nc][N] is the Ultralytics default; [N][4+nc] appears in some re-exports. */
    static boolean isTransposed(float[][] out, int numClasses) {
        int channels = 4 + numClasses;
        if (out.length == channels && out[0].length != channels) return false;
        if (out[0].length == channels && out.length != channels) return true;
        return out.length > out[0].length; // ambiguous: anchors normally outnumber channels
    }

    YoloDecoder.Letterbox letterboxParams(int w, int h) {
        double scale = Math.min((double) inputW / w, (double) inputH / h);
        double padX = (inputW - w * scale) / 2.0, padY = (inputH - h * scale) / 2.0;
        return new YoloDecoder.Letterbox(scale, padX, padY);
    }

    /** Letterbox resize, BGR-&gt;RGB, /255, HWC-&gt;CHW. */
    private float[] preprocess(Mat bgr, YoloDecoder.Letterbox lb) {
        int nw = (int) Math.round(bgr.cols() * lb.scale()), nh = (int) Math.round(bgr.rows() * lb.scale());
        Mat resized = new Mat(), canvas = new Mat(inputH, inputW, CvType.CV_8UC3, new Scalar(114, 114, 114));
        Mat rgb = new Mat(), f = new Mat();
        try {
            Imgproc.resize(bgr, resized, new Size(nw, nh), 0, 0, Imgproc.INTER_LINEAR);
            int px = (int) Math.floor(lb.padX()), py = (int) Math.floor(lb.padY());
            Mat roi = canvas.submat(new Rect(px, py, Math.min(nw, inputW - px), Math.min(nh, inputH - py)));
            resized.submat(0, roi.rows(), 0, roi.cols()).copyTo(roi);
            roi.release();
            Imgproc.cvtColor(canvas, rgb, Imgproc.COLOR_BGR2RGB);
            rgb.convertTo(f, CvType.CV_32FC3, 1.0 / 255.0);
            float[] hwc = new float[inputW * inputH * 3];
            f.get(0, 0, hwc);
            float[] chw = new float[hwc.length];
            int plane = inputW * inputH;
            for (int i = 0; i < plane; i++) {
                chw[i] = hwc[i * 3];
                chw[plane + i] = hwc[i * 3 + 1];
                chw[2 * plane + i] = hwc[i * 3 + 2];
            }
            return chw;
        } finally {
            resized.release(); canvas.release(); rgb.release(); f.release();
        }
    }

    @Override public boolean isReady() { return true; }
    @Override public List<String> labels() { return labels; }
    @Override public String description() { return description; }
    public int inputWidth() { return inputW; }
    public int inputHeight() { return inputH; }

    @Override
    public void close() {
        try {
            if (session != null) session.close();
        } catch (OrtException e) {
            LOG.warn("Error closing ONNX session: {}", e.getMessage());
        }
    }

}
