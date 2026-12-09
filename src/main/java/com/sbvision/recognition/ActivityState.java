package com.sbvision.recognition;

import java.util.Map;

/**
 * Temporally smoothed classification.
 * @param confidence   smoothed confidence of the reported activity
 * @param smoothedScores window-averaged score per recognised activity
 * @param ambiguous    two activities were too close to call
 * @param framesInState consecutive frames this state has been reported
 */
public record ActivityState(Activity activity, double confidence, Map<Activity, Double> smoothedScores,
                            boolean ambiguous, int framesInState, String reason) {
    public static ActivityState initial() {
        return new ActivityState(Activity.UNKNOWN, 0, Map.of(), false, 0, "warming up");
    }
}
