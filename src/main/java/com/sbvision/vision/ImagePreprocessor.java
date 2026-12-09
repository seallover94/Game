package com.sbvision.vision;

import org.opencv.core.Mat;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;

/** Resizes frames to the configured analysis resolution and produces the colour spaces we need. */
public final class ImagePreprocessor {
    private final int analysisWidth;

    public ImagePreprocessor(int analysisWidth) {
        if (analysisWidth < 16) throw new IllegalArgumentException("analysisWidth too small");
        this.analysisWidth = analysisWidth;
    }

    /** Returns a NEW Mat resized to the analysis width (never upscales). Caller releases. */
    public Mat resize(Mat bgr) {
        Mat out = new Mat();
        if (bgr.cols() <= analysisWidth) {
            bgr.copyTo(out);
            return out;
        }
        double scale = (double) analysisWidth / bgr.cols();
        Imgproc.resize(bgr, out, new Size(analysisWidth, Math.max(1, Math.round(bgr.rows() * scale))), 0, 0, Imgproc.INTER_AREA);
        return out;
    }

    public static Mat toHsv(Mat bgr) {
        Mat hsv = new Mat();
        Imgproc.cvtColor(bgr, hsv, Imgproc.COLOR_BGR2HSV);
        return hsv;
    }

    public static Mat toGray(Mat bgr) {
        Mat g = new Mat();
        Imgproc.cvtColor(bgr, g, Imgproc.COLOR_BGR2GRAY);
        return g;
    }

    public int analysisWidth() { return analysisWidth; }
}
