package com.sbvision.recognition;

import com.sbvision.capture.MatConverter;
import org.opencv.core.Mat;
import org.opencv.core.Point;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;

/** Draws recognised objects and the current state onto a copy of the analysis frame. */
public final class PreviewRenderer {
    private final int width;

    public PreviewRenderer(int width) { this.width = width; }

    public BufferedImage render(Mat bgr, List<RecognizedObject> objects, ActivityState state) {
        Mat canvas = new Mat();
        try {
            double s = Math.min(1.0, (double) width / bgr.cols());
            if (s < 1.0) Imgproc.resize(bgr, canvas, new Size(bgr.cols() * s, bgr.rows() * s), 0, 0, Imgproc.INTER_AREA);
            else bgr.copyTo(canvas);
            for (RecognizedObject o : objects) {
                Scalar c = color(o.activity());
                Point p1 = new Point(o.box().x() * s, o.box().y() * s);
                Point p2 = new Point((o.box().x() + o.box().width()) * s, (o.box().y() + o.box().height()) * s);
                Imgproc.rectangle(canvas, p1, p2, c, o.source() == ObjectSource.MODEL ? 2 : 1);
                Imgproc.putText(canvas, String.format(Locale.ROOT, "%s %.2f", o.label(), o.confidence()),
                        new Point(p1.x, Math.max(10, p1.y - 3)), Imgproc.FONT_HERSHEY_SIMPLEX, 0.35, c, 1);
            }
            String txt = String.format(Locale.ROOT, "%s %.0f%%", state.activity(), state.confidence() * 100);
            Imgproc.rectangle(canvas, new Point(0, 0), new Point(170, 22), new Scalar(0, 0, 0), -1);
            Imgproc.putText(canvas, txt, new Point(5, 16), Imgproc.FONT_HERSHEY_SIMPLEX, 0.55, color(state.activity()), 1);
            return MatConverter.toBufferedImage(canvas);
        } finally {
            canvas.release();
        }
    }

    private static Scalar color(Activity a) {
        return switch (a) {
            case MINING -> new Scalar(255, 200, 0);    // BGR: cyan-ish
            case FISHING -> new Scalar(255, 120, 40);  // blue
            case FARMING -> new Scalar(40, 220, 40);   // green
            case COMBAT -> new Scalar(60, 60, 255);    // red
            case IDLE -> new Scalar(200, 200, 200);
            case UNKNOWN -> new Scalar(0, 165, 255);   // orange
        };
    }
}
