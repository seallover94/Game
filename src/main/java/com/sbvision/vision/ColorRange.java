package com.sbvision.vision;

import org.opencv.core.Core;
import org.opencv.core.Mat;
import org.opencv.core.Scalar;

/**
 * An HSV range in OpenCV units (H 0-180, S/V 0-255). If hLow &gt; hHigh the hue range wraps around
 * red (e.g. 170..8).
 */
public record ColorRange(String name, int hLow, int sLow, int vLow, int hHigh, int sHigh, int vHigh) {

    /** Writes a binary mask (255 = in range) for an HSV image into dst. */
    public void mask(Mat hsv, Mat dst) {
        if (hLow <= hHigh) {
            Core.inRange(hsv, new Scalar(hLow, sLow, vLow), new Scalar(hHigh, sHigh, vHigh), dst);
        } else {
            Mat a = new Mat(), b = new Mat();
            try {
                Core.inRange(hsv, new Scalar(hLow, sLow, vLow), new Scalar(180, sHigh, vHigh), a);
                Core.inRange(hsv, new Scalar(0, sLow, vLow), new Scalar(hHigh, sHigh, vHigh), b);
                Core.bitwise_or(a, b, dst);
            } finally {
                a.release();
                b.release();
            }
        }
    }

    public boolean contains(double h, double s, double v) {
        boolean hueOk = hLow <= hHigh ? (h >= hLow && h <= hHigh) : (h >= hLow || h <= hHigh);
        return hueOk && s >= sLow && s <= sHigh && v >= vLow && v <= vHigh;
    }
}
