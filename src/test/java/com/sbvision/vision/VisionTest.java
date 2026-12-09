package com.sbvision.vision;

import com.sbvision.TestSupport;
import com.sbvision.capture.MatConverter;
import com.sbvision.recognition.Activity;
import com.sbvision.tools.SyntheticSceneGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Point;
import org.opencv.core.Rect;
import org.opencv.core.Scalar;
import org.opencv.imgproc.Imgproc;

import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VisionTest {
    @BeforeAll static void init() { TestSupport.init(); }

    private static Mat solid(int w, int h, Scalar bgr) { return new Mat(h, w, CvType.CV_8UC3, bgr); }

    @Test
    void preprocessorDownscalesKeepingAspectAndNeverUpscales() {
        ImagePreprocessor p = new ImagePreprocessor(640);
        Mat big = solid(1920, 1080, new Scalar(1, 2, 3)), small = solid(320, 200, new Scalar(1, 2, 3));
        Mat a = p.resize(big), b = p.resize(small);
        assertEquals(640, a.cols());
        assertEquals(360, a.rows());
        assertEquals(320, b.cols());
        big.release(); small.release(); a.release(); b.release();
    }

    @Test
    void colourFractionAndHueWrap() {
        Mat m = solid(100, 100, new Scalar(0, 0, 0));
        Imgproc.rectangle(m, new Point(0, 0), new Point(49, 99), new Scalar(30, 30, 220), -1); // red half
        Mat hsv = ImagePreprocessor.toHsv(m);
        ColorRange red = new ColorRange("red", 170, 150, 100, 10, 255, 255);
        assertTrue(red.hLow() > red.hHigh());
        assertEquals(0.5, ColorAnalyzer.fraction(hsv, red), 0.01);
        assertEquals(1.0, ColorAnalyzer.fraction(hsv, red, new Rect(0, 0, 50, 100)), 0.01);
        assertTrue(red.contains(175, 200, 200));
        assertTrue(red.contains(5, 200, 200));
        assertFalse(red.contains(90, 200, 200));
        m.release(); hsv.release();
    }

    @Test
    void blobsAreFoundWithBoxesAndAreaFilter() {
        Mat m = solid(200, 200, new Scalar(0, 0, 0));
        Imgproc.rectangle(m, new Point(10, 10), new Point(29, 29), new Scalar(30, 30, 220), -1);  // 400 px
        Imgproc.rectangle(m, new Point(100, 100), new Point(102, 102), new Scalar(30, 30, 220), -1); // 9 px
        Mat hsv = ImagePreprocessor.toHsv(m);
        List<Blob> blobs = ColorAnalyzer.blobs(hsv, new ColorRange("r", 170, 150, 100, 10, 255, 255), 50, 10000, null);
        assertEquals(1, blobs.size());
        assertEquals(new BoundingBox(10, 10, 20, 20), blobs.get(0).box());
        assertEquals(1.0, blobs.get(0).fillRatio(), 1e-9);
        m.release(); hsv.release();
    }

    @Test
    void relativeRegionsAreClipped() {
        Mat m = solid(100, 50, new Scalar(0, 0, 0));
        Rect r = ColorAnalyzer.relative(m, 0.9, 0.9, 0.5, 0.5);
        assertTrue(r.x + r.width <= 100 && r.y + r.height <= 50);
        m.release();
    }

    @Test
    void motionTrackerSeparatesCrosshairChangeFromCameraMotion() {
        try (MotionTracker t = new MotionTracker()) {
            Mat a = solid(320, 180, new Scalar(100, 100, 100));
            assertEquals(MotionInfo.NONE, t.update(a));
            assertEquals(0, t.update(a).globalChange(), 1e-9);
            Mat b = a.clone();
            Imgproc.rectangle(b, new Point(140, 70), new Point(180, 110), new Scalar(0, 0, 0), -1);
            MotionInfo m = t.update(b);
            assertTrue(m.centerChange() > 0.3, "center " + m.centerChange());
            assertFalse(m.cameraMotion());
            assertFalse(m.changedRegions().isEmpty());
            Mat c = solid(320, 180, new Scalar(250, 250, 250));
            assertTrue(t.update(c).cameraMotion());
            a.release(); b.release(); c.release();
        }
    }

    @Test
    void hudDetectsScoreboardAndChatChanges() {
        SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 1);
        Mat scene = g.render(Activity.IDLE);
        Mat hsv = ImagePreprocessor.toHsv(scene);
        HudAnalyzer hud = new HudAnalyzer();
        HudInfo first = hud.analyze(hsv);
        assertTrue(first.scoreboardVisible(), "scoreboard " + first.scoreboardText());
        assertTrue(first.hotbarVisible());
        assertTrue(first.events().isEmpty());
        for (int i = 0; i < 3; i++) {
            Point p = new Point(10, 560 + i * 20);
            Imgproc.putText(scene, "[NPC] Chat message number " + i, new Point(p.x + 2, p.y + 2), Imgproc.FONT_HERSHEY_PLAIN, 1.2, new Scalar(10, 10, 10), 2);
            Imgproc.putText(scene, "[NPC] Chat message number " + i, p, Imgproc.FONT_HERSHEY_PLAIN, 1.2, new Scalar(255, 255, 255), 1);
        }
        Mat hsv2 = ImagePreprocessor.toHsv(scene);
        HudInfo second = hud.analyze(hsv2);
        assertTrue(second.hasEvent(HudAnalyzer.EVT_CHAT), "chat " + first.chatText() + " -> " + second.chatText());
        scene.release(); hsv.release(); hsv2.release();
    }

    @Test
    void templateMatcherFindsIconAcrossScales() {
        Mat scene = solid(300, 200, new Scalar(40, 40, 40));
        Mat icon = new Mat(20, 20, CvType.CV_8UC1, new Scalar(0));
        Imgproc.circle(icon, new Point(10, 10), 7, new Scalar(255), -1);
        Imgproc.line(icon, new Point(0, 0), new Point(19, 19), new Scalar(128), 2);
        Mat gray = ImagePreprocessor.toGray(scene);
        Mat roi = gray.submat(new Rect(150, 80, 20, 20));
        icon.copyTo(roi);
        try (TemplateMatcher tm = new TemplateMatcher(0.8)) {
            tm.add(new TemplateMatcher.Template("fishing", "bite_alert", icon));
            List<TemplateMatcher.Match> m = tm.match(gray);
            assertEquals(1, m.size());
            assertEquals(150, m.get(0).box().x(), 1);
            assertEquals(80, m.get(0).box().y(), 1);
        }
        scene.release(); gray.release();
    }

    @Test
    void boundingBoxIou() {
        BoundingBox a = new BoundingBox(0, 0, 10, 10);
        assertEquals(1, a.iou(a), 1e-12);
        assertEquals(0, a.iou(new BoundingBox(20, 20, 5, 5)), 1e-12);
        assertEquals(25.0 / 175.0, a.iou(new BoundingBox(5, 5, 10, 10)), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> new BoundingBox(0, 0, -1, 1));
    }

    @Test
    void matConversionRoundTrip() {
        BufferedImage img = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
        img.setRGB(1, 2, 0x112233);
        Mat m = MatConverter.toMat(img);
        double[] px = m.get(2, 1);
        assertArrayEquals(new double[]{0x33, 0x22, 0x11}, px); // BGR
        BufferedImage back = MatConverter.toBufferedImage(m);
        assertEquals(0x112233, back.getRGB(1, 2) & 0xFFFFFF);
        m.release();
    }

    @Test
    void colourOverridesFromConfig() {
        var cfg = new com.sbvision.config.AppConfig();
        cfg.colorOverrides.put("water", new com.sbvision.config.AppConfig.ColorRangeConfig(90, 50, 50, 130, 255, 255));
        assertEquals(90, new ColorProfiles(cfg).get("water").hLow());
        assertThrows(IllegalArgumentException.class, () -> new ColorProfiles().get("nope"));
    }
}
