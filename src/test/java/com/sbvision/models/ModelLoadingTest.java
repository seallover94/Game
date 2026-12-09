package com.sbvision.models;

import com.sbvision.TestSupport;
import com.sbvision.config.AppConfig;
import com.sbvision.recognition.Activity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Scalar;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModelLoadingTest {
    @BeforeAll static void init() { TestSupport.init(); }

    static Path fixture(Path dir) throws Exception {
        Path dst = dir.resolve("tiny.onnx");
        try (var in = ModelLoadingTest.class.getResourceAsStream("/models/tiny_yolov8_test.onnx")) {
            Files.copy(in, dst);
        }
        return dst;
    }

    @Test
    void loadsUltralyticsStyleModelAndRunsInference(@TempDir Path dir) throws Exception {
        try (OnnxYoloDetector det = new OnnxYoloDetector(fixture(dir), null, 0.25f, 0.45, 1)) {
            assertEquals(List.of("bobber", "ruby"), det.labels(), "labels from embedded metadata");
            assertEquals(64, det.inputWidth());
            Mat img = new Mat(128, 128, CvType.CV_8UC3, new Scalar(10, 20, 30));
            List<Detection> d = det.detect(img);
            img.release();
            assertEquals(2, d.size(), "overlapping bobber suppressed by NMS, low scores filtered: " + d);
            Detection bobber = d.stream().filter(x -> x.label().equals("bobber")).findFirst().orElseThrow();
            assertEquals(0.9f, bobber.confidence(), 1e-4);
            // model 64x64 => image 128x128 scale 2; cx=16,w=8 => x from 24, width 16
            assertEquals(24, bobber.box().x(), 1e-3);
            assertEquals(16, bobber.box().width(), 1e-3);
            Detection ruby = d.stream().filter(x -> x.label().equals("ruby")).findFirst().orElseThrow();
            assertEquals(Activity.MINING, LabelTaxonomy.activityOf(ruby.label()).orElseThrow());
        }
    }

    @Test
    void letterboxingNonSquareImages(@TempDir Path dir) throws Exception {
        try (OnnxYoloDetector det = new OnnxYoloDetector(fixture(dir), null, 0.25f, 0.45, 1)) {
            Mat img = new Mat(64, 128, CvType.CV_8UC3, new Scalar(0, 0, 0)); // scale .5, padY 16
            Detection b = det.detect(img).stream().filter(x -> x.label().equals("bobber")).findFirst().orElseThrow();
            img.release();
            assertEquals(24, b.box().x(), 1e-3);
            assertEquals(0, b.box().y(), 1e-3); // (12-16)/.5 clamped at 0
        }
    }

    @Test
    void sidecarMetadataOverridesLabels(@TempDir Path dir) throws Exception {
        Path model = fixture(dir);
        Files.writeString(dir.resolve("tiny.json"), "{\"name\":\"t\",\"version\":\"1.2\",\"labels\":[\"a\",\"b\"]}");
        ModelManager mm = new ModelManager(modelCfg(dir));
        ModelMetadata meta = mm.readMetadata(model).orElseThrow();
        try (OnnxYoloDetector det = new OnnxYoloDetector(model, meta, 0.25f, 0.45, 1)) {
            assertEquals(List.of("a", "b"), det.labels());
            assertTrue(det.description().contains("v1.2"));
        }
    }

    @Test
    void missingModelFileFailsClearly() {
        ModelLoadException e = assertThrows(ModelLoadException.class,
                () -> new OnnxYoloDetector(Path.of("does-not-exist.onnx"), null, 0.3f, 0.4, 1));
        assertTrue(e.getMessage().contains("not found"));
    }

    @Test
    void corruptModelFileFailsWithoutCrashing(@TempDir Path dir) throws Exception {
        Path bad = dir.resolve("bad.onnx");
        Files.writeString(bad, "this is not an onnx model");
        ModelManager mm = new ModelManager(modelCfg(dir));
        ModelStatus s = mm.loadDefault();
        assertEquals(ModelStatus.State.FAILED, s.state());
        assertFalse(mm.detector().isReady(), "falls back to no detector");
    }

    @Test
    void noModelDirectoryMeansNotConfigured(@TempDir Path dir) {
        ModelManager mm = new ModelManager(modelCfg(dir.resolve("none")));
        assertEquals(ModelStatus.State.NOT_CONFIGURED, mm.loadDefault().state());
        assertSame(ObjectDetector.NONE, mm.detector());
    }

    @Test
    void managerLoadsAndHotSwapsModels(@TempDir Path dir) throws Exception {
        fixture(dir);
        ModelManager mm = new ModelManager(modelCfg(dir));
        assertEquals(1, mm.scan().size());
        assertEquals(64, mm.scan().get(0).sha256().length());
        assertEquals(ModelStatus.State.READY, mm.loadDefault().state());
        ObjectDetector first = mm.detector();
        assertEquals(ModelStatus.State.READY, mm.load(mm.scan().get(0)).state());
        assertNotSame(first, mm.detector());
        mm.unload();
        assertFalse(mm.detector().isReady());
        mm.close();
    }

    @Test
    void parsesUltralyticsNames() {
        assertEquals(List.of("bobber", "class_1", "wheat"), OnnxYoloDetector.parseNames("{0: 'bobber', 2: \"wheat\"}"));
    }

    private static AppConfig.Model modelCfg(Path dir) {
        AppConfig.Model m = new AppConfig.Model();
        m.modelsDir = dir.toString();
        return m;
    }
}
