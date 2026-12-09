package com.sbvision.activities.farming;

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
import org.opencv.core.Rect;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Farming cues:
 * <ul>
 *   <li>Crop colours (wheat, pumpkin, melon, nether wart, cocoa, sugar cane) and dominant crop type.</li>
 *   <li>Generic crop/leaf green (weak on its own: grass is everywhere in Minecraft).</li>
 *   <li>Tilled farmland visible between rows.</li>
 *   <li>Harvesting: crop coverage at the crosshair drops sharply while the camera is steady =&gt; CROP_HARVESTED.</li>
 * </ul>
 * Penalised by water and stone dominance.
 */
public final class FarmingRecognizer extends AbstractActivityRecognizer {
    public static final String EVT_HARVEST = "CROP_HARVESTED";
    private static final String[] CROPS = {"wheat", "pumpkin", "melon", "netherwart", "cocoa", "sugarcane"};

    private double prevCenterCrop = -1;
    private double harvestEma;
    private String dominantCrop = "none";

    public FarmingRecognizer(ColorProfiles colors) { super(colors); }

    @Override public Activity activity() { return Activity.FARMING; }

    public String dominantCrop() { return dominantCrop; }

    @Override
    protected Map<String, Double> weights() {
        return Map.of("crops", 0.38, "green", 0.15, "farmland", 0.17, "harvesting", 0.30,
                "water_penalty", -0.3, "stone_penalty", -0.25);
    }

    @Override
    protected Map<String, Double> features(FrameAnalysis f, List<RecognizedObject> objects, List<VisionEvent> events) {
        double area = f.area();
        Rect world = ColorAnalyzer.relative(f.hsv(), 0, 0.2, 1, 0.68);

        double cropTotal = 0, bestFrac = 0;
        String best = "none";
        for (String c : CROPS) {
            double fr = ColorAnalyzer.fraction(f.hsv(), colors.get("crop_" + c), world);
            cropTotal += fr;
            if (fr > bestFrac) { bestFrac = fr; best = c; }
        }
        double green = ColorAnalyzer.fraction(f.hsv(), colors.get("crop_green"), world);
        double farmland = ColorAnalyzer.fraction(f.hsv(), colors.get("farmland"), world);
        double water = ColorAnalyzer.fraction(f.hsv(), colors.get("water"), world);
        double stone = ColorAnalyzer.fraction(f.hsv(), colors.get("stone"), world);
        dominantCrop = bestFrac > 0.02 ? best : (green > 0.25 ? "green_crop" : "none");

        if (bestFrac > 0.02) {
            int added = 0;
            for (Blob b : ColorAnalyzer.blobs(f.hsv(), colors.get("crop_" + best), area * 0.002, area * 0.5, world)) {
                if (added++ >= 8) break;
                double conf = ConfidenceScorer.clamp01(0.35 + 0.65 * Math.min(1, bestFrac / 0.2));
                objects.add(new RecognizedObject("crop:" + best, activity(), conf, b.box(), ObjectSource.COLOR_HEURISTIC));
            }
        }

        // Harvest detection on the crosshair region.
        Rect center = ColorAnalyzer.relative(f.hsv(), 0.35, 0.35, 0.3, 0.35);
        double centerCrop = ColorAnalyzer.fraction(f.hsv(), colors.get("crop_green"), center);
        for (String c : CROPS) centerCrop += ColorAnalyzer.fraction(f.hsv(), colors.get("crop_" + c), center);
        boolean harvested = false;
        if (prevCenterCrop >= 0 && !f.motion().cameraMotion() && prevCenterCrop - centerCrop > 0.12) {
            harvested = true;
            events.add(event(EVT_HARVEST, ConfidenceScorer.clamp01(0.5 + (prevCenterCrop - centerCrop)),
                    String.format("%s coverage at crosshair %.2f -> %.2f", dominantCrop, prevCenterCrop, centerCrop), f));
        }
        prevCenterCrop = centerCrop;
        harvestEma = ema(harvestEma, harvested ? 1 : 0, 0.2);

        Map<String, Double> feats = new LinkedHashMap<>();
        feats.put("crops", ConfidenceScorer.saturate(cropTotal, 0.18));
        feats.put("green", ConfidenceScorer.saturate(green, 0.40));
        feats.put("farmland", ConfidenceScorer.saturate(farmland, 0.12));
        feats.put("harvesting", ConfidenceScorer.saturate(harvestEma, 0.5));
        feats.put("water_penalty", ConfidenceScorer.saturate(water, 0.35));
        feats.put("stone_penalty", ConfidenceScorer.saturate(stone, 0.5));
        return feats;
    }

    @Override
    public void reset() {
        prevCenterCrop = -1;
        harvestEma = 0;
        dominantCrop = "none";
    }
}
