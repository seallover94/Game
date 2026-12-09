package com.sbvision.activities.combat;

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
import com.sbvision.vision.TextLineDetector;
import com.sbvision.vision.TextLineDetector.TextLine;
import org.opencv.core.Core;
import org.opencv.core.Mat;
import org.opencv.core.Rect;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Combat cues (Hypixel SkyBlock shows most of combat as floating text):
 * <ul>
 *   <li>Mob nametags with health ("[Lv10] Zombie 85/100❤"): short shadowed text lines in the world
 *       view containing health-red / health-green glyphs.</li>
 *   <li>Damage numbers: text lines that newly appear between frames (crits are gold/rainbow)
 *       =&gt; DAMAGE_DEALT events.</li>
 *   <li>Boss bar: a wide, thin saturated bar at the top centre (slayers, dragons, bosses).</li>
 *   <li>Player hurt: a sudden red shift of the whole frame =&gt; PLAYER_HURT.</li>
 *   <li>A nametag disappearing after taking damage =&gt; MOB_KILLED (low confidence: it may just have walked away).</li>
 * </ul>
 */
public final class CombatRecognizer extends AbstractActivityRecognizer {
    public static final String EVT_DAMAGE = "DAMAGE_DEALT";
    public static final String EVT_HURT = "PLAYER_HURT";
    public static final String EVT_BOSS = "BOSS_BAR_SHOWN";
    public static final String EVT_KILL = "MOB_KILLED";

    private static final ColorRange BOSS_BAR = new ColorRange("boss_bar", 0, 140, 140, 180, 255, 255);

    private List<TextLine> previousLines = List.of();
    private double damageEma, hurtEma, prevRedShift = Double.NaN;
    private boolean bossVisible;
    private long lastDamageSeq = -100;

    public CombatRecognizer(ColorProfiles colors) { super(colors); }

    @Override public Activity activity() { return Activity.COMBAT; }

    @Override
    protected Map<String, Double> weights() {
        return Map.of("health_nametags", 0.38, "damage_numbers", 0.30, "boss_bar", 0.17, "player_hurt", 0.07,
                "text_lines", 0.08);
    }

    @Override
    protected Map<String, Double> features(FrameAnalysis f, List<RecognizedObject> objects, List<VisionEvent> events) {
        // World view: exclude the scoreboard (right), chat (bottom-left) and hotbar/action bar (bottom).
        Rect world = ColorAnalyzer.relative(f.hsv(), 0.02, 0.06, 0.76, 0.66);
        List<TextLine> lines = TextLineDetector.detect(f.hsv(), world);

        int healthTags = 0;
        for (TextLine l : lines) {
            if (l.healthColoured()) {
                healthTags++;
                objects.add(new RecognizedObject("mob_nametag", activity(),
                        ConfidenceScorer.clamp01(0.4 + 2 * (l.redFraction() + l.greenFraction())), l.box(), ObjectSource.COLOR_HEURISTIC));
            }
        }

        // New text lines that were not there last frame (and camera steady) = damage numbers / new tags.
        int fresh = 0;
        if (!f.motion().cameraMotion()) {
            for (TextLine l : lines) {
                if (l.healthColoured() && l.greenFraction() > l.redFraction()) continue; // a fresh nametag, not damage
                boolean seen = previousLines.stream().anyMatch(p -> p.box().iou(l.box()) > 0.3);
                if (!seen) {
                    fresh++;
                    objects.add(new RecognizedObject(l.goldFraction() > 0.08 ? "damage_number:crit" : "damage_number",
                            activity(), 0.5, l.box(), ObjectSource.COLOR_HEURISTIC));
                }
            }
            // A health nametag that vanished right after damage was dealt.
            if (f.sequence() - lastDamageSeq <= 10) {
                for (TextLine p : previousLines) {
                    if (p.healthColoured() && lines.stream().noneMatch(l -> l.box().iou(p.box()) > 0.2)) {
                        events.add(event(EVT_KILL, 0.4, "health nametag disappeared after damage", f));
                        break;
                    }
                }
            }
        }
        if (fresh > 0 && !previousLines.isEmpty()) {
            lastDamageSeq = f.sequence();
            events.add(event(EVT_DAMAGE, ConfidenceScorer.clamp01(0.4 + 0.15 * fresh), fresh + " new damage text line(s)", f));
        }
        damageEma = ema(damageEma, fresh > 0 && !previousLines.isEmpty() ? 1 : 0, 0.25);
        previousLines = lines;

        // Boss bar: wide thin saturated blob in the top-centre strip.
        Rect top = ColorAnalyzer.relative(f.hsv(), 0.25, 0.0, 0.5, 0.09);
        double boss = 0;
        for (Blob b : ColorAnalyzer.blobs(f.hsv(), BOSS_BAR, f.width() * 0.08, f.area(), top)) {
            if (b.box().width() > f.width() * 0.18 && b.aspect() > 8) {
                boss = 1;
                objects.add(new RecognizedObject("boss_bar", activity(), 0.7, b.box(), ObjectSource.COLOR_HEURISTIC));
                break;
            }
        }
        if (boss > 0 && !bossVisible) events.add(event(EVT_BOSS, 0.7, "boss bar appeared", f));
        bossVisible = boss > 0;

        // Player hurt: whole-frame red shift jumps compared with the previous frame.
        Mat bgr = f.bgr();
        var mean = Core.mean(bgr).val; // B, G, R
        double redShift = mean[2] - (mean[0] + mean[1]) / 2;
        boolean hurt = !Double.isNaN(prevRedShift) && redShift - prevRedShift > 18 && !f.motion().cameraMotion();
        if (hurt) events.add(event(EVT_HURT, 0.5, String.format("red shift +%.0f", redShift - prevRedShift), f));
        prevRedShift = redShift;
        hurtEma = ema(hurtEma, hurt ? 1 : 0, 0.3);

        Map<String, Double> feats = new LinkedHashMap<>();
        feats.put("health_nametags", ConfidenceScorer.saturate(healthTags, 2));
        feats.put("damage_numbers", ConfidenceScorer.saturate(damageEma, 0.4));
        feats.put("boss_bar", boss);
        feats.put("player_hurt", ConfidenceScorer.saturate(hurtEma, 0.3));
        feats.put("text_lines", ConfidenceScorer.saturate(lines.size(), 4));
        return feats;
    }

    @Override
    public void reset() {
        previousLines = new ArrayList<>();
        damageEma = hurtEma = 0;
        prevRedShift = Double.NaN;
        bossVisible = false;
        lastDamageSeq = -100;
    }

}
