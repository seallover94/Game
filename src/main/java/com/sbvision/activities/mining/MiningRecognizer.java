package com.sbvision.activities.mining;

import com.sbvision.activities.AbstractActivityRecognizer;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.ConfidenceScorer;
import com.sbvision.recognition.FrameAnalysis;
import com.sbvision.recognition.ObjectSource;
import com.sbvision.recognition.RecognizedObject;
import com.sbvision.recognition.VisionEvent;
import com.sbvision.vision.Blob;
import com.sbvision.vision.ColorAnalyzer;
import com.sbvision.vision.ColorProfiles;
import com.sbvision.vision.ColorRange;
import com.sbvision.vision.MotionInfo;
import org.opencv.core.Rect;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mining cues:
 * <ul>
 *   <li>Gemstone veins: large, strongly saturated stained-glass blobs (ruby, amber, topaz, jade, sapphire, amethyst, jasper).</li>
 *   <li>Dwarven Mines ores: mithril (cyan prismarine / light-blue wool) coverage.</li>
 *   <li>Stone-dominated, darker enclosed environment.</li>
 *   <li>Block breaking: sustained change concentrated at the crosshair while the camera is mostly still;
 *       a sharp spike is reported as a BLOCK_BROKEN event.</li>
 * </ul>
 * Penalised by foliage and water coverage (outdoor farm / fishing scenes).
 */
public final class MiningRecognizer extends AbstractActivityRecognizer {
    public static final String EVT_BLOCK_BROKEN = "BLOCK_BROKEN";
    private static final String[] GEMS = {"ruby", "amber", "topaz", "jade", "sapphire", "amethyst", "jasper"};

    private double breakingEma;
    private long lastBreakSeq = -100;

    public MiningRecognizer(ColorProfiles colors) { super(colors); }

    @Override public Activity activity() { return Activity.MINING; }

    @Override
    protected Map<String, Double> weights() {
        return Map.of("gemstones", 0.35, "mithril", 0.22, "stone", 0.2, "breaking", 0.18, "enclosed", 0.05,
                "foliage_penalty", -0.25, "water_penalty", -0.25);
    }

    @Override
    protected Map<String, Double> features(FrameAnalysis f, List<RecognizedObject> objects, List<VisionEvent> events) {
        double area = f.area();
        Rect world = ColorAnalyzer.relative(f.hsv(), 0, 0, 1, 0.88); // exclude hotbar

        double gemArea = 0;
        for (String g : GEMS) {
            ColorRange r = colors.get("gem_" + g);
            for (Blob b : ColorAnalyzer.blobs(f.hsv(), r, area * 0.002, area * 0.6, world)) {
                if (b.fillRatio() < 0.35) continue; // veins are solid blocks, not thin text
                gemArea += b.area();
                if (objects.size() < 25) {
                    double conf = ConfidenceScorer.clamp01(0.4 + 0.6 * Math.min(1, b.area() / (area * 0.03)));
                    objects.add(new RecognizedObject("gemstone:" + g, activity(), conf, b.box(), ObjectSource.COLOR_HEURISTIC));
                }
            }
        }
        double mithril = ColorAnalyzer.fraction(f.hsv(), colors.get("mithril_cyan"), world);
        for (Blob b : ColorAnalyzer.blobs(f.hsv(), colors.get("mithril_cyan"), area * 0.004, area * 0.6, world)) {
            if (objects.size() >= 30) break;
            objects.add(new RecognizedObject("ore:mithril", activity(), 0.5, b.box(), ObjectSource.COLOR_HEURISTIC));
        }
        double stone = ColorAnalyzer.fraction(f.hsv(), colors.get("stone"), world);
        double foliage = ColorAnalyzer.fraction(f.hsv(), colors.get("foliage"), world);
        double water = ColorAnalyzer.fraction(f.hsv(), colors.get("water"), world);
        double brightness = ColorAnalyzer.meanBrightness(f.hsv()) / 255.0;

        MotionInfo m = f.motion();
        boolean focusedChange = !m.cameraMotion() && m.centerChange() > 0.04 && m.centerChange() > 2 * m.globalChange();
        breakingEma = ema(breakingEma, focusedChange ? 1 : 0, 0.3);
        if (!m.cameraMotion() && m.centerChange() > 0.25 && m.globalChange() < 0.15 && f.sequence() - lastBreakSeq > 2) {
            lastBreakSeq = f.sequence();
            events.add(event(EVT_BLOCK_BROKEN, ConfidenceScorer.clamp01(0.4 + breakingEma * 0.6),
                    String.format("crosshair change %.2f", m.centerChange()), f));
        }

        Map<String, Double> feats = new LinkedHashMap<>();
        feats.put("gemstones", ConfidenceScorer.saturate(gemArea / area, 0.06));
        feats.put("mithril", ConfidenceScorer.saturate(mithril, 0.10));
        feats.put("stone", ConfidenceScorer.saturate(stone, 0.45));
        feats.put("breaking", breakingEma);
        feats.put("enclosed", ConfidenceScorer.clamp01((0.6 - brightness) / 0.35));
        feats.put("foliage_penalty", ConfidenceScorer.saturate(foliage, 0.35));
        feats.put("water_penalty", ConfidenceScorer.saturate(water, 0.35));
        return feats;
    }

    @Override
    public void reset() {
        breakingEma = 0;
        lastBreakSeq = -100;
    }
}
