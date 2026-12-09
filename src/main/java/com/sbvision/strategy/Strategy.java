package com.sbvision.strategy;

import com.sbvision.recognition.Activity;

public record Strategy(
        String name,
        Activity activity,
        String reasoning,
        double confidence,
        double estimatedCoinsPerHour,
        double estimatedXpPerHour,
        String location,
        String equipment
) {
    public static Strategy idle(String reason) {
        return new Strategy("idle", Activity.IDLE, reason, 0.0, 0, 0, "None", "None");
    }

    public static Strategy of(String name, Activity activity, String reason,
                               double confidence, double cph, double xph, String location) {
        return new Strategy(name, activity, reason, confidence, cph, xph, location, "Default");
    }
}
