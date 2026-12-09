package com.sbvision.capture;

import org.opencv.core.CvType;
import org.opencv.core.Mat;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferInt;

/** Fast conversions between {@link BufferedImage} and BGR {@link Mat}. */
public final class MatConverter {
    private MatConverter() {}

    public static Mat toMat(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        Mat mat = new Mat(h, w, CvType.CV_8UC3);
        switch (img.getType()) {
            case BufferedImage.TYPE_3BYTE_BGR -> {
                byte[] data = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
                mat.put(0, 0, data);
            }
            case BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_INT_ARGB_PRE -> {
                int[] px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
                mat.put(0, 0, intsToBgr(px));
            }
            default -> {
                int[] px = img.getRGB(0, 0, w, h, null, 0, w);
                mat.put(0, 0, intsToBgr(px));
            }
        }
        return mat;
    }

    private static byte[] intsToBgr(int[] px) {
        byte[] out = new byte[px.length * 3];
        for (int i = 0, j = 0; i < px.length; i++) {
            int p = px[i];
            out[j++] = (byte) (p & 0xFF);
            out[j++] = (byte) ((p >> 8) & 0xFF);
            out[j++] = (byte) ((p >> 16) & 0xFF);
        }
        return out;
    }

    /** Converts a BGR (or grayscale) Mat into a BufferedImage (copy). */
    public static BufferedImage toBufferedImage(Mat mat) {
        int type = mat.channels() == 1 ? BufferedImage.TYPE_BYTE_GRAY : BufferedImage.TYPE_3BYTE_BGR;
        BufferedImage img = new BufferedImage(mat.cols(), mat.rows(), type);
        byte[] data = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        Mat src = mat.isContinuous() ? mat : mat.clone();
        src.get(0, 0, data);
        if (src != mat) src.release();
        return img;
    }
}
