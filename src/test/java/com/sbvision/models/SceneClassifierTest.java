package com.sbvision.models;

import com.sbvision.TestSupport;
import com.sbvision.capture.Frame;
import com.sbvision.config.AppConfig;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionEngine;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.tools.SyntheticSceneGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Scalar;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SceneClassifierTest {
    @BeforeAll static void init() { TestSupport.init(); }

    static Path fixture(Path dir) throws Exception {
        Path dst = dir.resolve("cls.onnx");
        try (var in = SceneClassifierTest.class.getResourceAsStream("/models/tiny_cls_test.onnx")) { Files.copy(in, dst); }
        return dst;
    }

    @Test
    void classifiesWithEmbeddedLabels(@TempDir Path dir) throws Exception {
        Path f = fixture(dir);
        assertTrue(OnnxSceneClassifier.isClassifier(f, null));
        assertFalse(OnnxSceneClassifier.isClassifier(ModelLoadingTest.fixture(dir), null), "detector is not a classifier");
        try (OnnxSceneClassifier c = new OnnxSceneClassifier(f, null, 1)) {
            Mat m = new Mat(90, 160, CvType.CV_8UC3, new Scalar(1, 2, 3));
            Map<Activity, Double> p = c.classify(m);
            m.release();
            assertEquals(0.7, p.get(Activity.FISHING), 1e-5);
            assertEquals(0.05, p.get(Activity.MINING), 1e-5);
            assertEquals(4, p.size());
        }
    }

    @Test
    void softmaxAppliedOnlyToLogits() {
        float[] probs = {0.2f, 0.8f};
        assertSame(probs, OnnxSceneClassifier.softmaxIfNeeded(probs));
        float[] s = OnnxSceneClassifier.softmaxIfNeeded(new float[]{2f, 0f});
        assertEquals(1.0, s[0] + s[1], 1e-6);
        assertTrue(s[0] > s[1]);
    }

    @Test
    void managerRoutesClassifierAndDetectorToSeparateSlots(@TempDir Path dir) throws Exception {
        fixture(dir);
        ModelLoadingTest.fixture(dir);
        AppConfig.Model cfg = new AppConfig.Model();
        cfg.modelsDir = dir.toString();
        try (ModelManager mm = new ModelManager(cfg)) {
            assertEquals(ModelStatus.State.READY, mm.loadDefault().state());
            assertTrue(mm.classifier().isReady());
            assertTrue(mm.detector().isReady());
            mm.unload();
            assertFalse(mm.classifier().isReady());
        }
    }

    @Test
    void classifierOverridesMisleadingHeuristics(@TempDir Path dir) throws Exception {
        // Fixture says FISHING 0.7 / MINING 0.05; the frame is a (synthetic) mining scene.
        try (OnnxSceneClassifier c = new OnnxSceneClassifier(fixture(dir), null, 1);
             RecognitionEngine e = TestSupport.engine(TestSupport.config())) {
            SyntheticSceneGenerator g = new SyntheticSceneGenerator(640, 360, 1);
            RecognitionResult without;
            try (Frame f = new Frame(0, Instant.now(), g.render(Activity.MINING), "s")) { without = e.process(f); }
            e.setClassifier(() -> c);
            e.reset();
            RecognitionResult with;
            try (Frame f = new Frame(1, Instant.now(), g.render(Activity.MINING), "s")) { with = e.process(f); }
            assertTrue(with.frameScore(Activity.MINING) < without.frameScore(Activity.MINING) - 0.4,
                    without.frameScore(Activity.MINING) + " -> " + with.frameScore(Activity.MINING));
            assertTrue(with.frameScore(Activity.FISHING) > 0.4);
            assertTrue(with.modelActive());
            assertEquals(0.7, with.evidence().get(Activity.FISHING).features().get("scene_classifier"), 1e-5);
        }
    }
}
