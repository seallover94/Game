package com.sbvision.recognition;

import com.sbvision.TestSupport;
import com.sbvision.capture.Frame;
import com.sbvision.config.AppConfig;
import com.sbvision.tools.SyntheticSceneGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class RecognitionEngineTest {
    @BeforeAll static void init() { TestSupport.init(); }

    private static RecognitionResult runSequence(RecognitionEngine e, Activity a, int frames, boolean animate) {
        SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 11);
        RecognitionResult last = null;
        for (int i = 0; i < frames; i++) {
            double t = animate ? (double) i / frames : 0;
            try (Frame f = new Frame(i, Instant.now().plusMillis(i * 100L), g.render(a, t), "synthetic")) {
                last = e.process(f);
                assertNotNull(last, "frame " + i + " failed");
            }
        }
        return last;
    }

    @ParameterizedTest
    @EnumSource(value = Activity.class, names = {"MINING", "FISHING", "FARMING"})
    void recognisesSyntheticActivityAfterSmoothing(Activity a) {
        try (RecognitionEngine e = TestSupport.engine(TestSupport.config())) {
            RecognitionResult r = runSequence(e, a, 10, false);
            assertEquals(a, r.state().activity(), r.state().reason() + " " + r.evidence());
            assertTrue(r.state().confidence() >= 0.55, "confidence " + r.state().confidence());
            assertEquals(a, r.rawBest());
        }
    }

    @Test
    void staticNonActivitySceneIsIdle() {
        try (RecognitionEngine e = TestSupport.engine(TestSupport.config())) {
            RecognitionResult r = runSequence(e, Activity.IDLE, 10, false);
            assertEquals(Activity.IDLE, r.state().activity(), r.state().reason() + " " + r.evidence());
        }
    }

    @Test
    void separatesActivitiesWithClearMargin() {
        try (RecognitionEngine e = TestSupport.engine(TestSupport.config())) {
            for (Activity a : Activity.RECOGNISED) {
                e.reset();
                RecognitionResult r = runSequence(e, a, 1, false);
                double own = r.frameScore(a);
                for (Activity other : Activity.RECOGNISED) {
                    if (other != a) assertTrue(own - r.frameScore(other) > 0.3,
                            a + " vs " + other + ": " + r.evidence());
                }
            }
        }
    }

    @Test
    void fishingEventsAreDetected() {
        try (RecognitionEngine e = TestSupport.engine(TestSupport.config())) {
            SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 3);
            java.util.Set<String> seen = new java.util.HashSet<>();
            double[] ts = {0, 0, 0, 0, 0, 0, 0.6, 0.6}; // steady bobber, then dip + "!!!"
            for (int i = 0; i < ts.length; i++) {
                try (Frame f = new Frame(i, Instant.now(), g.render(Activity.FISHING, ts[i]), "s")) {
                    RecognitionResult r = e.process(f);
                    r.events().forEach(ev -> seen.add(ev.type()));
                    assertTrue(r.objects().stream().anyMatch(o -> o.label().equals("bobber")), "bobber not found in frame " + i);
                }
            }
            assertTrue(seen.contains("BOBBER_CAST"), seen.toString());
            assertTrue(seen.contains("BOBBER_DIP"), seen.toString());
            assertTrue(seen.contains("BITE_ALERT"), seen.toString());
        }
    }

    @Test
    void farmingHarvestEventDetected() {
        try (RecognitionEngine e = TestSupport.engine(TestSupport.config())) {
            SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 3);
            boolean harvested = false;
            double[] ts = {0, 0, 0, 1.0};
            for (int i = 0; i < ts.length; i++) {
                try (Frame f = new Frame(i, Instant.now(), g.render(Activity.FARMING, ts[i]), "s")) {
                    harvested |= e.process(f).events().stream().anyMatch(ev -> ev.type().equals("CROP_HARVESTED"));
                }
            }
            assertTrue(harvested);
        }
    }

    @Test
    void miningRecognisesGemstoneObjects() {
        try (RecognitionEngine e = TestSupport.engine(TestSupport.config())) {
            RecognitionResult r = runSequence(e, Activity.MINING, 1, false);
            assertTrue(r.objects().stream().anyMatch(o -> o.label().equals("gemstone:ruby")), r.objects().toString());
            assertTrue(r.objects().stream().anyMatch(o -> o.label().equals("gemstone:amethyst")));
            assertTrue(r.objects().stream().anyMatch(o -> o.label().equals("ore:mithril")));
        }
    }

    @Test
    void recognizerFailureIsIsolated() {
        AppConfig cfg = TestSupport.config();
        ActivityRecognizer broken = new ActivityRecognizer() {
            public Activity activity() { return Activity.MINING; }
            public ActivityEvidence analyze(FrameAnalysis f) { throw new IllegalStateException("boom"); }
        };
        var p = new com.sbvision.vision.ColorProfiles();
        try (RecognitionEngine e = new RecognitionEngine(cfg, () -> com.sbvision.models.ObjectDetector.NONE, null,
                java.util.List.of(broken, new com.sbvision.activities.fishing.FishingRecognizer(p)))) {
            SyntheticSceneGenerator g = new SyntheticSceneGenerator(640, 360, 1);
            try (Frame f = new Frame(0, Instant.now(), g.render(Activity.FISHING), "s")) {
                RecognitionResult r = e.process(f);
                assertNotNull(r);
                assertEquals(0, r.frameScore(Activity.MINING));
                assertTrue(r.frameScore(Activity.FISHING) > 0.5);
            }
        }
    }
}
