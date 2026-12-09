package com.sbvision.models;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import com.sbvision.recognition.Activity;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Rect;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Runs an Ultralytics YOLOv8-cls (or any NCHW image classifier) ONNX model. Preprocessing matches
 * Ultralytics classification: resize shorter side to the input size, centre crop, RGB, /255.
 * Class names must be activity names (mining, fishing, farming, idle); unknown names are ignored.
 */
public final class OnnxSceneClassifier implements SceneClassifier {
    private static final Logger LOG = LoggerFactory.getLogger(OnnxSceneClassifier.class);
    private final OrtEnvironment env;
    private final OrtSession session;
    private final String inputName;
    private final int size;
    private final List<String> labels;
    private final String description;

    public OnnxSceneClassifier(Path modelPath, ModelMetadata meta, int threads) throws ModelLoadException {
        if (!Files.isRegularFile(modelPath)) throw new ModelLoadException("Model file not found: " + modelPath);
        try {
            env = OrtEnvironment.getEnvironment();
            OrtSession.SessionOptions o = new OrtSession.SessionOptions();
            o.setIntraOpNumThreads(Math.max(1, threads));
            session = env.createSession(modelPath.toString(), o);
        } catch (OrtException | RuntimeException e) {
            throw new ModelLoadException("ONNX Runtime could not load " + modelPath + ": " + e.getMessage(), e);
        }
        try {
            inputName = session.getInputNames().iterator().next();
            long[] shape = ((TensorInfo) session.getInputInfo().get(inputName).getInfo()).getShape();
            size = shape.length == 4 && shape[3] > 0 ? (int) shape[3] : (meta != null ? meta.inputWidth : 224);
            List<String> l = new ArrayList<>(meta != null ? meta.labels : List.of());
            if (l.isEmpty()) {
                String names = session.getMetadata().getCustomMetadata().get("names");
                if (names != null) l = OnnxYoloDetector.parseNames(names);
            }
            if (l.isEmpty()) throw new ModelLoadException("Classifier has no class labels (add a sidecar .json with \"labels\")");
            labels = List.copyOf(l);
            description = modelPath.getFileName() + " v" + (meta != null ? meta.version : "?") + " (scene classifier "
                    + size + "px, classes " + labels + ")";
            LOG.info("Loaded {}", description);
        } catch (OrtException | ModelLoadException | RuntimeException e) {
            close();
            throw e instanceof ModelLoadException m ? m : new ModelLoadException("Cannot inspect " + modelPath + ": " + e.getMessage(), e);
        }
    }

    /** True if the ONNX file is a classifier: Ultralytics metadata task=classify, or 2-D output. */
    public static boolean isClassifier(Path modelPath, ModelMetadata meta) {
        if (meta != null && meta.format != null && meta.format.toLowerCase(Locale.ROOT).contains("cls")) return true;
        try (OrtSession s = OrtEnvironment.getEnvironment().createSession(modelPath.toString(), new OrtSession.SessionOptions())) {
            String task = s.getMetadata().getCustomMetadata().get("task");
            if (task != null) return task.equals("classify");
            var out = s.getOutputInfo().values().iterator().next().getInfo();
            return out instanceof TensorInfo ti && ti.getShape().length == 2;
        } catch (OrtException | RuntimeException e) {
            return false;
        }
    }

    @Override
    public Map<Activity, Double> classify(Mat bgr) {
        float[] input = preprocess(bgr);
        try (OnnxTensor t = OnnxTensor.createTensor(env, FloatBuffer.wrap(input), new long[]{1, 3, size, size});
             OrtSession.Result r = session.run(Map.of(inputName, t))) {
            float[] probs = ((float[][]) r.get(0).getValue())[0];
            probs = softmaxIfNeeded(probs);
            Map<Activity, Double> out = new EnumMap<>(Activity.class);
            for (int i = 0; i < probs.length && i < labels.size(); i++) {
                try {
                    out.merge(Activity.valueOf(labels.get(i).toUpperCase(Locale.ROOT)), (double) probs[i], Double::sum);
                } catch (IllegalArgumentException ignored) { /* non-activity class */ }
            }
            return out;
        } catch (OrtException e) {
            throw new IllegalStateException("Classification failed: " + e.getMessage(), e);
        }
    }

    static float[] softmaxIfNeeded(float[] v) {
        double sum = 0;
        boolean probs = true;
        for (float x : v) { sum += x; if (x < 0 || x > 1) probs = false; }
        if (probs && Math.abs(sum - 1) < 1e-3) return v;
        float max = Float.NEGATIVE_INFINITY;
        for (float x : v) max = Math.max(max, x);
        double s = 0;
        float[] o = new float[v.length];
        for (int i = 0; i < v.length; i++) { o[i] = (float) Math.exp(v[i] - max); s += o[i]; }
        for (int i = 0; i < v.length; i++) o[i] /= (float) s;
        return o;
    }

    private float[] preprocess(Mat bgr) {
        double scale = (double) size / Math.min(bgr.cols(), bgr.rows());
        int w = Math.max(size, (int) Math.round(bgr.cols() * scale)), h = Math.max(size, (int) Math.round(bgr.rows() * scale));
        Mat resized = new Mat(), rgb = new Mat(), f = new Mat();
        try {
            Imgproc.resize(bgr, resized, new Size(w, h), 0, 0, Imgproc.INTER_LINEAR);
            Mat crop = resized.submat(new Rect((w - size) / 2, (h - size) / 2, size, size));
            Imgproc.cvtColor(crop, rgb, Imgproc.COLOR_BGR2RGB);
            crop.release();
            rgb.convertTo(f, CvType.CV_32FC3, 1.0 / 255.0);
            float[] hwc = new float[size * size * 3];
            f.get(0, 0, hwc);
            float[] chw = new float[hwc.length];
            int plane = size * size;
            for (int i = 0; i < plane; i++) {
                chw[i] = hwc[i * 3];
                chw[plane + i] = hwc[i * 3 + 1];
                chw[2 * plane + i] = hwc[i * 3 + 2];
            }
            return chw;
        } finally {
            resized.release(); rgb.release(); f.release();
        }
    }

    @Override public boolean isReady() { return true; }
    @Override public String description() { return description; }

    @Override
    public void close() {
        try { if (session != null) session.close(); } catch (OrtException e) { LOG.warn("close: {}", e.getMessage()); }
    }
}
