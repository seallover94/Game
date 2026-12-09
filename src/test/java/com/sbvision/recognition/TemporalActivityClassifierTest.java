package com.sbvision.recognition;

import com.sbvision.config.AppConfig;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TemporalActivityClassifierTest {
    private static AppConfig.Classifier cfg() {
        AppConfig.Classifier c = new AppConfig().classifier;
        c.windowSize = 5;
        c.switchFrames = 3;
        c.minConfidence = 0.55;
        c.ambiguityMargin = 0.1;
        c.idleThreshold = 0.25;
        c.idleMotionThreshold = 0.01;
        return c;
    }

    private static Map<Activity, Double> s(double m, double fi, double fa) {
        return Map.of(Activity.MINING, m, Activity.FISHING, fi, Activity.FARMING, fa);
    }

    @Test
    void warmsUpThenDecides() {
        TemporalActivityClassifier c = new TemporalActivityClassifier(cfg());
        assertEquals(Activity.UNKNOWN, c.update(s(0.9, 0.1, 0.1), 0.05).activity());
        assertEquals(Activity.UNKNOWN, c.update(s(0.9, 0.1, 0.1), 0.05).activity());
        ActivityState st = c.update(s(0.9, 0.1, 0.1), 0.05);
        assertEquals(Activity.MINING, st.activity());
        assertEquals(0.9, st.confidence(), 1e-9);
    }

    @Test
    void singleFrameGlitchDoesNotFlipState() {
        TemporalActivityClassifier c = new TemporalActivityClassifier(cfg());
        for (int i = 0; i < 5; i++) c.update(s(0.9, 0.1, 0.1), 0.05);
        assertEquals(Activity.MINING, c.update(s(0.0, 1.0, 0.0), 0.05).activity());
        assertEquals(Activity.MINING, c.update(s(0.9, 0.1, 0.1), 0.05).activity());
    }

    @Test
    void sustainedChangeSwitchesAfterHysteresis() {
        TemporalActivityClassifier c = new TemporalActivityClassifier(cfg());
        for (int i = 0; i < 5; i++) c.update(s(0.9, 0.1, 0.1), 0.05);
        int frames = 0;
        ActivityState st;
        do {
            st = c.update(s(0.05, 0.95, 0.05), 0.05);
            frames++;
        } while (st.activity() != Activity.FISHING && frames < 20);
        assertEquals(Activity.FISHING, st.activity());
        assertTrue(frames >= 3, "needs at least switchFrames frames, took " + frames);
        assertTrue(frames <= 8, "should not take too long, took " + frames);
    }

    @Test
    void closeScoresAreAmbiguousUnknown() {
        TemporalActivityClassifier c = new TemporalActivityClassifier(cfg());
        ActivityState st = null;
        for (int i = 0; i < 6; i++) st = c.update(s(0.7, 0.65, 0.1), 0.05);
        assertEquals(Activity.UNKNOWN, st.activity());
        assertTrue(st.ambiguous());
    }

    @Test
    void lowScoresAndStillnessIsIdle_lowScoresWithMotionIsUnknown() {
        TemporalActivityClassifier c = new TemporalActivityClassifier(cfg());
        ActivityState st = null;
        for (int i = 0; i < 6; i++) st = c.update(s(0.1, 0.05, 0.1), 0.0);
        assertEquals(Activity.IDLE, st.activity());

        TemporalActivityClassifier moving = new TemporalActivityClassifier(cfg());
        for (int i = 0; i < 6; i++) st = moving.update(s(0.1, 0.05, 0.1), 0.3);
        assertEquals(Activity.UNKNOWN, st.activity());
        assertFalse(st.ambiguous());
    }

    @Test
    void resetClearsHistory() {
        TemporalActivityClassifier c = new TemporalActivityClassifier(cfg());
        for (int i = 0; i < 5; i++) c.update(s(0.9, 0.1, 0.1), 0.05);
        c.reset();
        assertEquals(Activity.UNKNOWN, c.current().activity());
        assertEquals(Activity.UNKNOWN, c.update(s(0.0, 0.9, 0.0), 0.05).activity());
    }
}
