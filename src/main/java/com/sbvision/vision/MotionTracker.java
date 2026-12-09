package com.sbvision.vision;

import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Rect;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;

import java.util.ArrayList;
import java.util.List;

/**
 * Tracks visual changes between consecutive frames with blurred absolute differencing on a
 * downscaled grayscale image. Not thread-safe: one instance per stream.
 */
public final class MotionTracker implements AutoCloseable {
    private static final int WORK_WIDTH = 160;
    private final int pixelThreshold;
    private final double cameraMotionFraction;
    private Mat previous;

    public MotionTracker() { this(25, 0.45); }

    public MotionTracker(int pixelThreshold, double cameraMotionFraction) {
        this.pixelThreshold = pixelThreshold;
        this.cameraMotionFraction = cameraMotionFraction;
    }

    public MotionInfo update(Mat bgr) {
        Mat gray = ImagePreprocessor.toGray(bgr);
        Mat small = new Mat();
        double scale = Math.min(1.0, (double) WORK_WIDTH / gray.cols());
        Imgproc.resize(gray, small, new Size(Math.max(1, gray.cols() * scale), Math.max(1, gray.rows() * scale)), 0, 0, Imgproc.INTER_AREA);
        Imgproc.GaussianBlur(small, small, new Size(3, 3), 0);
        gray.release();

        if (previous == null || previous.size().width != small.size().width || previous.size().height != small.size().height) {
            if (previous != null) previous.release();
            previous = small;
            return MotionInfo.NONE;
        }
        Mat diff = new Mat(), bin = new Mat(), labels = new Mat(), stats = new Mat(), cents = new Mat();
        try {
            Core.absdiff(small, previous, diff);
            Imgproc.threshold(diff, bin, pixelThreshold, 255, Imgproc.THRESH_BINARY);
            double total = (double) bin.rows() * bin.cols();
            double global = Core.countNonZero(bin) / total;

            Rect c = ColorAnalyzer.relative(bin, 0.4, 0.35, 0.2, 0.3);
            Mat center = bin.submat(c);
            double centerChange = Core.countNonZero(center) / (double) (c.width * c.height);
            center.release();

            List<BoundingBox> regions = new ArrayList<>();
            int n = Imgproc.connectedComponentsWithStats(bin, labels, stats, cents, 8, CvType.CV_32S);
            int[] s = new int[5];
            double inv = 1.0 / scale;
            for (int i = 1; i < n && regions.size() < 16; i++) {
                stats.get(i, 0, s);
                if (s[Imgproc.CC_STAT_AREA] < 4) continue;
                regions.add(new BoundingBox(s[0] * inv, s[1] * inv, s[2] * inv, s[3] * inv));
            }
            regions.sort((a, b) -> Double.compare(b.area(), a.area()));
            return new MotionInfo(global, centerChange, global >= cameraMotionFraction, List.copyOf(regions));
        } finally {
            diff.release(); bin.release(); labels.release(); stats.release(); cents.release();
            previous.release();
            previous = small;
        }
    }

    public void reset() {
        if (previous != null) { previous.release(); previous = null; }
    }

    @Override public void close() { reset(); }
}
