package com.sbvision.recognition;

import com.sbvision.vision.HudInfo;
import com.sbvision.vision.MotionInfo;

import java.awt.image.BufferedImage;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Everything the engine knows about one processed frame. Immutable; safe to hand to other threads. */
public record RecognitionResult(
        long sequence,
        Instant timestamp,
        String source,
        ActivityState state,
        Map<Activity, ActivityEvidence> evidence,
        List<RecognizedObject> objects,
        List<VisionEvent> events,
        MotionInfo motion,
        HudInfo hud,
        double processingMillis,
        boolean modelActive,
        BufferedImage preview) {

    public double frameScore(Activity a) {
        ActivityEvidence e = evidence.get(a);
        return e == null ? 0 : e.score();
    }

    /** The per-frame winner, ignoring temporal smoothing. */
    public Activity rawBest() {
        Activity best = Activity.UNKNOWN;
        double s = 0;
        for (Activity a : Activity.RECOGNISED) if (frameScore(a) > s) { s = frameScore(a); best = a; }
        return best;
    }
}
