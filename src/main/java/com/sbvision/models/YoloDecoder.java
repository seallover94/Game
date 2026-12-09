package com.sbvision.models;

import com.sbvision.vision.BoundingBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure-Java decoding of YOLO outputs + class-aware non-maximum suppression. Separated from the
 * ONNX session so it can be unit tested on synthetic tensors.
 */
public final class YoloDecoder {
    private YoloDecoder() {}

    /** Letterbox transform used during preprocessing: model = (orig * scale) + pad. */
    public record Letterbox(double scale, double padX, double padY) {
        public BoundingBox toOriginal(double cx, double cy, double w, double h, int origW, int origH) {
            double x1 = (cx - w / 2 - padX) / scale, y1 = (cy - h / 2 - padY) / scale;
            double x2 = (cx + w / 2 - padX) / scale, y2 = (cy + h / 2 - padY) / scale;
            x1 = clamp(x1, 0, origW); x2 = clamp(x2, 0, origW);
            y1 = clamp(y1, 0, origH); y2 = clamp(y2, 0, origH);
            return new BoundingBox(x1, y1, Math.max(0, x2 - x1), Math.max(0, y2 - y1));
        }
    }

    /**
     * YOLOv8: tensor laid out [channels][anchors] where channels = 4 + numClasses
     * (cx, cy, w, h, class scores...). If {@code transposed} the layout is [anchors][channels].
     */
    public static List<Detection> decodeV8(float[][] out, boolean transposed, List<String> labels, float confThreshold,
                                           Letterbox lb, int origW, int origH) {
        int channels = transposed ? out[0].length : out.length;
        int anchors = transposed ? out.length : out[0].length;
        int nc = channels - 4;
        if (nc <= 0) throw new IllegalArgumentException("Output has no class channels: " + channels);
        List<Detection> dets = new ArrayList<>();
        for (int a = 0; a < anchors; a++) {
            int best = -1;
            float bestScore = confThreshold;
            for (int c = 0; c < nc; c++) {
                float s = transposed ? out[a][4 + c] : out[4 + c][a];
                if (s > bestScore) { bestScore = s; best = c; }
            }
            if (best < 0) continue;
            float cx = transposed ? out[a][0] : out[0][a];
            float cy = transposed ? out[a][1] : out[1][a];
            float w = transposed ? out[a][2] : out[2][a];
            float h = transposed ? out[a][3] : out[3][a];
            BoundingBox box = lb.toOriginal(cx, cy, w, h, origW, origH);
            if (box.area() <= 0) continue;
            dets.add(new Detection(best, labelOf(labels, best), bestScore, box));
        }
        return dets;
    }

    /** YOLOv5: [anchors][5 + nc] = cx, cy, w, h, objectness, class scores. */
    public static List<Detection> decodeV5(float[][] out, List<String> labels, float confThreshold,
                                           Letterbox lb, int origW, int origH) {
        List<Detection> dets = new ArrayList<>();
        for (float[] row : out) {
            float obj = row[4];
            if (obj < confThreshold) continue;
            int best = -1;
            float bestScore = 0;
            for (int c = 5; c < row.length; c++) {
                if (row[c] > bestScore) { bestScore = row[c]; best = c - 5; }
            }
            float conf = obj * bestScore;
            if (best < 0 || conf < confThreshold) continue;
            BoundingBox box = lb.toOriginal(row[0], row[1], row[2], row[3], origW, origH);
            if (box.area() <= 0) continue;
            dets.add(new Detection(best, labelOf(labels, best), conf, box));
        }
        return dets;
    }

    /** Greedy class-aware NMS. */
    public static List<Detection> nms(List<Detection> dets, double iouThreshold, int maxDetections) {
        List<Detection> sorted = new ArrayList<>(dets);
        sorted.sort(Comparator.comparingDouble(Detection::confidence).reversed());
        List<Detection> keep = new ArrayList<>();
        boolean[] removed = new boolean[sorted.size()];
        for (int i = 0; i < sorted.size() && keep.size() < maxDetections; i++) {
            if (removed[i]) continue;
            Detection d = sorted.get(i);
            keep.add(d);
            for (int j = i + 1; j < sorted.size(); j++) {
                if (!removed[j] && sorted.get(j).classId() == d.classId() && d.box().iou(sorted.get(j).box()) > iouThreshold) {
                    removed[j] = true;
                }
            }
        }
        return keep;
    }

    static String labelOf(List<String> labels, int id) {
        return id >= 0 && id < labels.size() ? labels.get(id) : "class_" + id;
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
