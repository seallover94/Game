package com.sbvision.vision;

import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Rect;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds lines of Minecraft-style floating text (mob nametags, damage numbers) in the world view:
 * shadowed glyph pixels are merged horizontally into line blobs and kept if they are wide and short.
 * Also reports how much of each line is health-red / health-green / crit-gold, which separates
 * "[Lv5] Zombie 100/100❤" nametags and damage numbers from ordinary signs.
 */
public final class TextLineDetector {
    public record TextLine(BoundingBox box, double redFraction, double greenFraction, double goldFraction) {
        public boolean healthColoured() { return redFraction > 0.08 || greenFraction > 0.08; }
    }

    private TextLineDetector() {}

    public static List<TextLine> detect(Mat hsv, Rect region) {
        Rect r = ColorAnalyzer.clip(region, hsv);
        Mat sub = hsv.submat(r);
        Mat text = HudAnalyzer.textMask(sub);
        Mat merged = new Mat(), labels = new Mat(), stats = new Mat(), cents = new Mat();
        Mat red = new Mat(), green = new Mat(), gold = new Mat();
        int kw = Math.max(5, hsv.cols() / 90);
        Mat kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, new Size(kw, 2));
        List<TextLine> out = new ArrayList<>();
        try {
            Imgproc.dilate(text, merged, kernel);
            Core.inRange(sub, new Scalar(0, 120, 200), new Scalar(8, 255, 255), red);
            Core.inRange(sub, new Scalar(45, 120, 200), new Scalar(75, 255, 255), green);
            Core.inRange(sub, new Scalar(15, 120, 200), new Scalar(30, 255, 255), gold);
            int n = Imgproc.connectedComponentsWithStats(merged, labels, stats, cents, 8, CvType.CV_32S);
            int[] s = new int[5];
            double maxH = Math.max(6, hsv.rows() * 0.05), minW = Math.max(8, hsv.cols() * 0.02);
            for (int i = 1; i < n; i++) {
                stats.get(i, 0, s);
                int w = s[2], h = s[3];
                if (h < 3 || h > maxH || w < minW || (double) w / h < 2.2) continue;
                Rect lr = new Rect(s[0], s[1], w, h);
                double area = (double) w * h;
                Mat rr = red.submat(lr), gg = green.submat(lr), oo = gold.submat(lr), tt = text.submat(lr);
                double glyphs = Math.max(1, Core.countNonZero(tt));
                if (glyphs / area < 0.04) { rr.release(); gg.release(); oo.release(); tt.release(); continue; }
                out.add(new TextLine(new BoundingBox(s[0] + r.x, s[1] + r.y, w, h),
                        Core.countNonZero(rr) / area, Core.countNonZero(gg) / area, Core.countNonZero(oo) / area));
                rr.release(); gg.release(); oo.release(); tt.release();
            }
        } finally {
            sub.release(); text.release(); merged.release(); labels.release(); stats.release(); cents.release();
            red.release(); green.release(); gold.release(); kernel.release();
        }
        return out;
    }
}
