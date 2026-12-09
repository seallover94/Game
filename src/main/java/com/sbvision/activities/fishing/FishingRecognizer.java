package com.sbvision.activities.fishing;

import com.sbvision.activities.AbstractActivityRecognizer;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.ConfidenceScorer;
import com.sbvision.recognition.FrameAnalysis;
import com.sbvision.recognition.ObjectSource;
import com.sbvision.recognition.RecognizedObject;
import com.sbvision.recognition.VisionEvent;
import com.sbvision.vision.Blob;
import com.sbvision.vision.BoundingBox;
import com.sbvision.vision.ColorAnalyzer;
import com.sbvision.vision.ColorProfiles;
import com.sbvision.vision.HudAnalyzer;
import com.sbvision.vision.TemplateMatcher;
import org.opencv.core.Rect;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fishing cues:
 * <ul>
 *   <li>Water coverage in the world view.</li>
 *   <li>Bobber: small saturated-red blob with a white half, surrounded by water.</li>
 *   <li>Bobber tracking: BOBBER_CAST (appears), BOBBER_DIP (sudden downward jump = bite), LINE_REELED (disappears).</li>
 *   <li>Bite alert: Hypixel's red "!!!" above the bobber, detected as a short row of tall red glyphs
 *       (or via a "fishing/bite_alert.png" template) =&gt; BITE_ALERT.</li>
 *   <li>CATCH_NOTIFICATION: a new chat/title line shortly after reeling in.</li>
 * </ul>
 */
public final class FishingRecognizer extends AbstractActivityRecognizer {
    public static final String EVT_CAST = "BOBBER_CAST";
    public static final String EVT_DIP = "BOBBER_DIP";
    public static final String EVT_REELED = "LINE_REELED";
    public static final String EVT_BITE = "BITE_ALERT";
    public static final String EVT_CATCH = "CATCH_NOTIFICATION";
    public static final String EVT_SEA_CREATURE = "SEA_CREATURE_SPAWNED";

    private BoundingBox lastBobber;
    private int framesWithout = 1000, framesWith;
    private long reeledAtSeq = -1000, lastBiteSeq = -1000;
    private double bobberMemory;
    private int prevTagCount;
    private long lastSeaCreatureSeq = -1000;

    public FishingRecognizer(ColorProfiles colors) { super(colors); }

    @Override public Activity activity() { return Activity.FISHING; }

    @Override
    protected Map<String, Double> weights() {
        return Map.of("water", 0.30, "bobber", 0.35, "bobber_memory", 0.25, "bite_alert", 0.10);
    }

    @Override
    protected Map<String, Double> features(FrameAnalysis f, List<RecognizedObject> objects, List<VisionEvent> events) {
        double area = f.area();
        Rect world = ColorAnalyzer.relative(f.hsv(), 0, 0.15, 1, 0.73);
        double water = ColorAnalyzer.fraction(f.hsv(), colors.get("water"), world);
        double lava = ColorAnalyzer.fraction(f.hsv(), colors.get("lava"), world);

        // --- bobber ---
        BoundingBox bobber = null;
        double bobberConf = 0;
        for (Blob b : ColorAnalyzer.blobs(f.hsv(), colors.get("bobber_red"), Math.max(4, area * 0.00004), area * 0.004, world)) {
            if (b.aspect() < 0.3 || b.aspect() > 3.0) continue;
            BoundingBox near = grow(b.box(), 1.0, f);
            BoundingBox around = grow(b.box(), 4.0, f);
            double white = ColorAnalyzer.fraction(f.hsv(), colors.get("bobber_white"), rect(near));
            Rect ar = rect(around);
            double wat = Math.max(ColorAnalyzer.fraction(f.hsv(), colors.get("water"), ar),
                    ColorAnalyzer.fraction(f.hsv(), colors.get("lava"), ar));
            if (wat < 0.15) continue;
            double c = ConfidenceScorer.clamp01(0.35 + 0.3 * Math.min(1, white / 0.08) + 0.35 * Math.min(1, wat / 0.5));
            if (c > bobberConf) { bobberConf = c; bobber = b.box(); }
        }
        if (bobber != null) {
            objects.add(new RecognizedObject("bobber", activity(), bobberConf, bobber, ObjectSource.COLOR_HEURISTIC));
        }
        trackBobber(bobber, bobberConf, f, events);
        bobberMemory = ema(bobberMemory, bobber != null ? bobberConf : 0, 0.15);

        // --- "!!!" bite alert: >=2 tall red glyphs on one row, above the bobber if one is known ---
        double alert = 0;
        List<Blob> red = ColorAnalyzer.blobs(f.hsv(), colors.get("alert_red"), 3, area * 0.002, world)
                .stream().filter(b -> b.aspect() < 0.6).toList();
        BoundingBox ref = bobber != null ? bobber : lastBobber;
        for (int i = 0; i < red.size() && alert == 0; i++) {
            Blob a = red.get(i);
            int aligned = 0;
            for (Blob b : red) {
                if (Math.abs(b.centroidY() - a.centroidY()) < a.box().height() * 0.3
                        && Math.abs(b.box().height() - a.box().height()) < a.box().height() * 0.3) aligned++;
            }
            boolean aboveBobber = ref == null || (a.centroidY() < ref.y() && Math.abs(a.centroidX() - ref.centerX()) < 8 * Math.max(4, ref.width()));
            if (aligned >= 2 && aboveBobber) {
                alert = Math.min(1, aligned / 3.0);
                objects.add(new RecognizedObject("bite_alert", activity(), alert, a.box(), ObjectSource.COLOR_HEURISTIC));
                if (f.sequence() - lastBiteSeq > 5) {
                    lastBiteSeq = f.sequence();
                    events.add(event(EVT_BITE, alert, aligned + " red glyphs above bobber", f));
                }
            }
        }

        // --- catch notification: chat/title change within ~3s worth of frames after reeling in ---
        if (f.sequence() - reeledAtSeq <= 30
                && (f.hud().hasEvent(HudAnalyzer.EVT_CHAT) || f.hud().hasEvent(HudAnalyzer.EVT_TITLE))) {
            events.add(event(EVT_CATCH, 0.6, "HUD message after reel-in", f));
            reeledAtSeq = -1000;
        }

        // --- sea creature: a new health nametag shortly after a bite or reel-in ---
        boolean recentCatch = f.sequence() - lastBiteSeq <= 40 || f.sequence() - reeledAtSeq <= 40;
        List<com.sbvision.vision.TextLineDetector.TextLine> tags = com.sbvision.vision.TextLineDetector
                .detect(f.hsv(), ColorAnalyzer.relative(f.hsv(), 0.02, 0.06, 0.76, 0.66)).stream()
                .filter(com.sbvision.vision.TextLineDetector.TextLine::healthColoured).toList();
        if (recentCatch && tags.size() > prevTagCount && !f.motion().cameraMotion() && f.sequence() - lastSeaCreatureSeq > 20) {
            lastSeaCreatureSeq = f.sequence();
            events.add(event(EVT_SEA_CREATURE, 0.55, "new health nametag after a catch", f));
        }
        prevTagCount = tags.size();

        Map<String, Double> feats = new LinkedHashMap<>();
        feats.put("water", ConfidenceScorer.saturate(Math.max(water, lava * 1.5), 0.30));
        feats.put("lava", ConfidenceScorer.saturate(lava, 0.2));
        feats.put("bobber", bobberConf);
        feats.put("bobber_memory", ConfidenceScorer.saturate(bobberMemory, 0.5));
        feats.put("bite_alert", alert);
        return feats;
    }

    private void trackBobber(BoundingBox bobber, double conf, FrameAnalysis f, List<VisionEvent> events) {
        if (bobber != null) {
            if (framesWithout >= 5 && conf > 0.5) events.add(event(EVT_CAST, conf, "bobber appeared", f));
            if (lastBobber != null && framesWith > 0) {
                double dy = bobber.centerY() - lastBobber.centerY();
                double dx = Math.abs(bobber.centerX() - lastBobber.centerX());
                if (dy > Math.max(2, 0.6 * lastBobber.height()) && dx < 2 * Math.max(2, lastBobber.width())
                        && !f.motion().cameraMotion()) {
                    events.add(event(EVT_DIP, conf, String.format("dropped %.1fpx", dy), f));
                }
            }
            lastBobber = bobber;
            framesWith++;
            framesWithout = 0;
        } else {
            if (framesWith >= 5 && framesWithout == 0 && !f.motion().cameraMotion()) {
                events.add(event(EVT_REELED, 0.6, "bobber disappeared", f));
                reeledAtSeq = f.sequence();
            }
            framesWithout++;
            if (framesWithout > 3) { framesWith = 0; lastBobber = null; }
        }
    }

    @Override
    protected void onTemplateMatch(TemplateMatcher.Match m, List<VisionEvent> events, FrameAnalysis f) {
        if (m.label().contains("bite") && f.sequence() - lastBiteSeq > 5) {
            lastBiteSeq = f.sequence();
            events.add(event(EVT_BITE, m.score(), "template " + m.label(), f));
        }
    }

    private static BoundingBox grow(BoundingBox b, double factor, FrameAnalysis f) {
        double gw = b.width() * factor, gh = b.height() * factor;
        double x = Math.max(0, b.x() - gw), y = Math.max(0, b.y() - gh);
        double w = Math.min(f.width() - x, b.width() + 2 * gw), h = Math.min(f.height() - y, b.height() + 2 * gh);
        return new BoundingBox(x, y, Math.max(1, w), Math.max(1, h));
    }

    private static Rect rect(BoundingBox b) {
        return new Rect((int) b.x(), (int) b.y(), Math.max(1, (int) b.width()), Math.max(1, (int) b.height()));
    }

    @Override
    public void reset() {
        lastBobber = null;
        framesWithout = 1000;
        framesWith = 0;
        reeledAtSeq = lastBiteSeq = -1000;
        bobberMemory = 0;
        prevTagCount = 0;
        lastSeaCreatureSeq = -1000;
    }
}
