package com.sbvision.vision;

import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Rect;
import org.opencv.imgproc.Imgproc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Colour-based measurements on HSV images. Stateless and thread-safe. */
public final class ColorAnalyzer {
    private ColorAnalyzer() {}

    /** Fraction [0,1] of pixels inside the region that fall in the colour range. */
    public static double fraction(Mat hsv, ColorRange range, Rect roi) {
        Mat sub = roi == null ? hsv : hsv.submat(clip(roi, hsv));
        Mat mask = new Mat();
        try {
            range.mask(sub, mask);
            double total = (double) mask.rows() * mask.cols();
            return total == 0 ? 0 : Core.countNonZero(mask) / total;
        } finally {
            mask.release();
            if (sub != hsv) sub.release();
        }
    }

    public static double fraction(Mat hsv, ColorRange range) { return fraction(hsv, range, null); }

    /**
     * Finds connected blobs in the colour range with area in [minArea, maxArea] (pixels).
     * A small morphological close merges texture speckle into solid regions. Sorted by area desc.
     */
    public static List<Blob> blobs(Mat hsv, ColorRange range, double minArea, double maxArea, Rect roi) {
        Rect r = roi == null ? new Rect(0, 0, hsv.cols(), hsv.rows()) : clip(roi, hsv);
        Mat sub = hsv.submat(r);
        Mat mask = new Mat(), labels = new Mat(), stats = new Mat(), cents = new Mat();
        Mat kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, new org.opencv.core.Size(3, 3));
        List<Blob> out = new ArrayList<>();
        try {
            range.mask(sub, mask);
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel);
            int n = Imgproc.connectedComponentsWithStats(mask, labels, stats, cents, 8, CvType.CV_32S);
            int[] s = new int[5];
            double[] c = new double[2];
            for (int i = 1; i < n; i++) {
                stats.get(i, 0, s);
                int area = s[Imgproc.CC_STAT_AREA];
                if (area < minArea || area > maxArea) continue;
                cents.get(i, 0, c);
                out.add(new Blob(new BoundingBox(s[0] + r.x, s[1] + r.y, s[2], s[3]), area, c[0] + r.x, c[1] + r.y));
            }
        } finally {
            sub.release(); mask.release(); labels.release(); stats.release(); cents.release(); kernel.release();
        }
        out.sort(Comparator.comparingDouble(Blob::area).reversed());
        return out;
    }

    /** Mean V (brightness, 0-255) of an HSV image. */
    public static double meanBrightness(Mat hsv) {
        return Core.mean(hsv).val[2];
    }

    public static Rect clip(Rect r, Mat m) {
        int x = Math.max(0, Math.min(r.x, m.cols() - 1));
        int y = Math.max(0, Math.min(r.y, m.rows() - 1));
        int w = Math.max(1, Math.min(r.width, m.cols() - x));
        int h = Math.max(1, Math.min(r.height, m.rows() - y));
        return new Rect(x, y, w, h);
    }

    /** Region given in relative coordinates [0,1]. */
    public static Rect relative(Mat m, double rx, double ry, double rw, double rh) {
        return clip(new Rect((int) (rx * m.cols()), (int) (ry * m.rows()),
                (int) Math.round(rw * m.cols()), (int) Math.round(rh * m.rows())), m);
    }
}
