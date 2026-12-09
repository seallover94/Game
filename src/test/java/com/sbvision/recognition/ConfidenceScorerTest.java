package com.sbvision.recognition;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConfidenceScorerTest {
    private static final Map<String, Double> W = Map.of("a", 0.5, "b", 0.5, "p", -0.5);

    @Test
    void boundsAreExact() {
        assertEquals(0.0, ConfidenceScorer.score(Map.of(), W, 0.35, 7), 1e-9);
        assertEquals(1.0, ConfidenceScorer.score(Map.of("a", 1.0, "b", 1.0), W, 0.35, 7), 1e-9);
    }

    @Test
    void monotonicInFeatures() {
        double prev = -1;
        for (double f = 0; f <= 1.0001; f += 0.1) {
            double s = ConfidenceScorer.score(Map.of("a", f, "b", f), W, 0.35, 7);
            assertTrue(s >= prev);
            prev = s;
        }
    }

    @Test
    void penaltiesReduceScoreAndClampAtZero() {
        double base = ConfidenceScorer.score(Map.of("a", 1.0), W, 0.35, 7);
        double pen = ConfidenceScorer.score(Map.of("a", 1.0, "p", 1.0), W, 0.35, 7);
        assertTrue(pen < base);
        assertEquals(0, ConfidenceScorer.score(Map.of("p", 1.0), W, 0.35, 7), 1e-9);
    }

    @Test
    void featureValuesAreClamped() {
        assertEquals(ConfidenceScorer.score(Map.of("a", 1.0, "b", 1.0), W, .35, 7),
                ConfidenceScorer.score(Map.of("a", 50.0, "b", 3.0), W, .35, 7), 1e-12);
        assertEquals(0, ConfidenceScorer.clamp01(Double.NaN));
    }

    @Test
    void noisyOrCombinesIndependentEvidence() {
        assertEquals(0, ConfidenceScorer.noisyOr(), 1e-12);
        assertEquals(0.5, ConfidenceScorer.noisyOr(0.5, 0), 1e-12);
        assertEquals(0.75, ConfidenceScorer.noisyOr(0.5, 0.5), 1e-12);
        assertEquals(1, ConfidenceScorer.noisyOr(1, 0.2), 1e-12);
    }

    @Test
    void saturate() {
        assertEquals(0.5, ConfidenceScorer.saturate(0.1, 0.2), 1e-12);
        assertEquals(1, ConfidenceScorer.saturate(3, 0.2), 1e-12);
        assertEquals(0, ConfidenceScorer.saturate(3, 0), 1e-12);
    }
}
