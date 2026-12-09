package com.sbvision.recognition;

import java.util.Map;

/**
 * Turns normalised features into a calibrated-ish confidence.
 * <pre>
 *   raw   = sum(w_i * f_i) / sum(positive w_i)        (negative weights act as penalties)
 *   score = sigmoid(steepness * (raw - midpoint))
 * </pre>
 * and fuses independent evidence sources with a noisy-OR. Pure functions, unit tested.
 */
public final class ConfidenceScorer {
    private ConfidenceScorer() {}

    public static double clamp01(double v) {
        if (Double.isNaN(v)) return 0;
        return Math.max(0, Math.min(1, v));
    }

    public static double sigmoid(double x) { return 1.0 / (1.0 + Math.exp(-x)); }

    public static double weightedRaw(Map<String, Double> features, Map<String, Double> weights) {
        double sum = 0, pos = 0;
        for (var e : weights.entrySet()) {
            double w = e.getValue();
            double f = clamp01(features.getOrDefault(e.getKey(), 0.0));
            sum += w * f;
            if (w > 0) pos += w;
        }
        return pos == 0 ? 0 : sum / pos;
    }

    public static double score(Map<String, Double> features, Map<String, Double> weights, double midpoint, double steepness) {
        double raw = weightedRaw(features, weights);
        // Rescale so that raw==0 maps exactly to 0 and raw==1 to ~1 (the sigmoid alone never reaches either).
        double lo = sigmoid(steepness * (0 - midpoint)), hi = sigmoid(steepness * (1 - midpoint));
        double s = (sigmoid(steepness * (raw - midpoint)) - lo) / (hi - lo);
        return clamp01(s);
    }

    /** Probability that at least one independent source is right. */
    public static double noisyOr(double... ps) {
        double q = 1;
        for (double p : ps) q *= 1 - clamp01(p);
        return 1 - q;
    }

    /** Saturating normalisation: value/fullAt clipped to [0,1]. */
    public static double saturate(double value, double fullAt) {
        return fullAt <= 0 ? 0 : clamp01(value / fullAt);
    }
}
