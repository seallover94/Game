package com.sbvision.recognition;

import java.util.List;
import java.util.Map;

/**
 * Output of one activity recogniser for one frame.
 * @param score     per-frame confidence [0,1] that this activity is happening
 * @param features  normalised feature values that produced the score (for explainability / tuning)
 */
public record ActivityEvidence(Activity activity, double score, Map<String, Double> features,
                               List<RecognizedObject> objects, List<VisionEvent> events, String summary) {
    public static ActivityEvidence empty(Activity a, String why) {
        return new ActivityEvidence(a, 0, Map.of(), List.of(), List.of(), why);
    }
}
