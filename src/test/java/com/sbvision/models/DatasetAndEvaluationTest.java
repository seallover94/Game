package com.sbvision.models;

import com.sbvision.TestSupport;
import com.sbvision.config.AppConfig;
import com.sbvision.database.Database;
import com.sbvision.database.DatasetRepository;
import com.sbvision.database.ModelRepository;
import com.sbvision.models.dataset.DatasetManager;
import com.sbvision.models.eval.ActivityEvaluator;
import com.sbvision.models.eval.DetectionEvaluator;
import com.sbvision.models.eval.EvaluationService;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionEngine;
import com.sbvision.tools.SyntheticSceneGenerator;
import com.sbvision.vision.BoundingBox;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opencv.core.Mat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DatasetAndEvaluationTest {
    @TempDir Path dir;
    private Database db;
    private DatasetManager ds;

    @BeforeEach
    void setUp() {
        TestSupport.init();
        db = Database.inMemory();
        ds = new DatasetManager(new DatasetRepository(db), dir.resolve("dataset"));
    }

    @AfterEach void tearDown() { db.close(); }

    @Test
    void captureDedupAnnotateAndExportYolo() throws Exception {
        SyntheticSceneGenerator g = new SyntheticSceneGenerator(320, 180, 1);
        Mat m = g.render(Activity.FISHING);
        long id = ds.addFrame(m, Activity.FISHING, "test");
        assertEquals(id, ds.addFrame(m, Activity.FISHING, "test"), "identical frame de-duplicated");
        m.release();
        ds.annotatePixels(id, "bobber", new BoundingBox(160, 90, 32, 18));
        var ann = ds.repository().annotations(id).get(0);
        assertEquals(0.5, ann.normBox().x(), 1e-9);

        Path out = dir.resolve("yolo");
        assertEquals(List.of("bobber"), ds.exportYolo(out));
        String yaml = Files.readString(out.resolve("data.yaml"));
        assertTrue(yaml.contains("0: bobber"));
        String split = ds.repository().findById(id).orElseThrow().split();
        Path label;
        try (var s = Files.list(out.resolve("labels").resolve(split))) { label = s.findFirst().orElseThrow(); }
        assertEquals("0 0.550000 0.550000 0.100000 0.100000", Files.readString(label).trim());
    }

    @Test
    void importFolderWithActivityLabelsAndYoloBoxes() throws Exception {
        SyntheticSceneGenerator.writeSamples(dir.resolve("in"), 3);
        Files.writeString(dir.resolve("in/mining/000.txt"), "1 0.5 0.5 0.2 0.2\n");
        assertEquals(12, ds.importFolder(dir.resolve("in"), List.of("bobber", "ruby")));
        assertEquals(12, ds.importFolder(dir.resolve("in"), List.of("bobber", "ruby")), "re-import is idempotent");
        assertEquals(12, ds.repository().images(null).size());
        assertEquals(1, ds.repository().annotationCount());
        assertEquals(List.of("ruby"), ds.repository().distinctAnnotationLabels());
        assertTrue(ds.repository().images(null).stream().allMatch(i -> i.activityLabel() != null));
    }

    @Test
    void stratifiedSplitPutsEachClassInValidation() throws Exception {
        SyntheticSceneGenerator.writeSamples(dir.resolve("in"), 5);
        ds.importFolder(dir.resolve("in"), null);
        ds.setValFraction(0.2);
        Map<String, Integer> val = ds.resplitStratified(1);
        assertEquals(4, val.size());
        val.values().forEach(v -> assertEquals(1, v));
        assertEquals(4, ds.repository().images(DatasetManager.VAL).size());
        assertEquals(16, ds.repository().images(DatasetManager.TRAIN).size());
        assertThrows(IllegalArgumentException.class, () -> ds.setValFraction(1.0));
    }

    @Test
    void detectionMetricsCountFalsePositivesAndNegatives() {
        BoundingBox gt1 = new BoundingBox(0, 0, 10, 10), gt2 = new BoundingBox(50, 50, 10, 10);
        List<DetectionEvaluator.Sample> samples = List.of(
                new DetectionEvaluator.Sample(1, List.of(new DetectionEvaluator.GroundTruth("bobber", gt1),
                        new DetectionEvaluator.GroundTruth("bobber", gt2)),
                        List.of(new Detection(0, "bobber", 0.9f, new BoundingBox(1, 1, 10, 10)),    // TP
                                new Detection(0, "bobber", 0.8f, new BoundingBox(1, 0, 10, 10)),    // duplicate => FP
                                new Detection(0, "bobber", 0.3f, new BoundingBox(200, 200, 5, 5)))) // FP; gt2 => FN
        );
        DetectionEvaluator.Report r = new DetectionEvaluator(0.5).evaluate(samples);
        assertEquals(1, r.tp());
        assertEquals(2, r.fp());
        assertEquals(1, r.fn());
        assertEquals(1.0 / 3, r.precision(), 1e-9);
        assertEquals(0.5, r.recall(), 1e-9);
        assertEquals(0.5, r.map50(), 1e-9); // P=1 up to R=.5, never reaches R=1
        assertEquals(3, r.errors().size());
        assertEquals(2, r.errors().stream().filter(e -> e.kind().equals("FP")).count());
    }

    @Test
    void perfectDetectorHasApOne() {
        BoundingBox b = new BoundingBox(0, 0, 10, 10);
        var r = new DetectionEvaluator(0.5).evaluate(List.of(new DetectionEvaluator.Sample(1,
                List.of(new DetectionEvaluator.GroundTruth("a", b)), List.of(new Detection(0, "a", 0.5f, b)))));
        assertEquals(1.0, r.map50(), 1e-9);
        assertTrue(r.errors().isEmpty());
    }

    @Test
    void activityConfusionMatrix() {
        ActivityEvaluator ev = new ActivityEvaluator(new AppConfig().classifier);
        ev.add(1, Activity.MINING, Activity.MINING, 0.9);
        ev.add(2, Activity.MINING, Activity.FARMING, 0.7);
        ev.add(3, Activity.FISHING, Activity.FISHING, 0.8);
        ev.add(4, Activity.IDLE, Activity.IDLE, 0);
        var r = ev.report();
        assertEquals(0.75, r.accuracy(), 1e-9);
        assertEquals(1, r.count(Activity.MINING, Activity.FARMING));
        assertEquals(0.5, r.perClass().get(Activity.MINING).recall(), 1e-9);
        assertEquals(0.0, r.perClass().get(Activity.FARMING).precision(), 1e-9);
        assertEquals(1, r.errors().size());
        assertTrue(ActivityEvaluator.format(r).contains("Accuracy: 0.750"));
    }

    @Test
    void decisionRuleMatchesClassifierThresholds() {
        AppConfig.Classifier c = new AppConfig().classifier;
        assertEquals(Activity.MINING, ActivityEvaluator.decide(Map.of(Activity.MINING, 0.9, Activity.FISHING, 0.1), c));
        assertEquals(Activity.UNKNOWN, ActivityEvaluator.decide(Map.of(Activity.MINING, 0.7, Activity.FISHING, 0.65), c));
        assertEquals(Activity.IDLE, ActivityEvaluator.decide(Map.of(Activity.MINING, 0.1), c));
        assertEquals(Activity.UNKNOWN, ActivityEvaluator.decide(Map.of(Activity.MINING, 0.4), c));
    }

    @Test
    void endToEndEvaluationOnSyntheticDatasetIsStoredWithErrorCases() throws Exception {
        SyntheticSceneGenerator.writeSamples(dir.resolve("in"), 5);
        ds.importFolder(dir.resolve("in"), null);
        ds.resplitStratified(3);
        // Mislabel one validation image on purpose: it must show up as a MISCLASSIFIED error case.
        var victim = ds.repository().images(DatasetManager.VAL).stream()
                .filter(i -> "MINING".equals(i.activityLabel())).findFirst().orElseThrow();
        ds.setActivityLabel(victim.id(), Activity.FARMING);

        ModelRepository models = new ModelRepository(db);
        AppConfig cfg = TestSupport.config();
        EvaluationService svc = new EvaluationService(ds, models, cfg);
        try (RecognitionEngine e = TestSupport.engine(cfg)) {
            ActivityEvaluator.Report r = svc.evaluateActivities(e, DatasetManager.VAL, null);
            assertEquals(4, r.total());
            assertEquals(0.75, r.accuracy(), 1e-9, ActivityEvaluator.format(r));
            assertThrows(IllegalStateException.class, () -> svc.evaluateDetector(ObjectDetector.NONE, DatasetManager.VAL, null));
        }
        var eval = models.evaluations(1).get(0);
        var cases = models.errorCases(eval.id(), "MISCLASSIFIED");
        assertEquals(1, cases.size());
        assertEquals(victim.id(), cases.get(0).imageId());
        assertEquals("MINING", cases.get(0).predicted());
    }

    @Test
    void detectorEvaluationWithRealOnnxModel() throws Exception {
        Path modelFile = ModelLoadingTest.fixture(dir);
        SyntheticSceneGenerator g = new SyntheticSceneGenerator(128, 128, 1);
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Mat m = g.render(Activity.FISHING, i * 0.1);
            ids.add(ds.addFrame(m, Activity.FISHING, "t"));
            m.release();
        }
        for (long id : ids) {
            ds.repository().updateSplit(id, DatasetManager.VAL);
            ds.annotatePixels(id, "bobber", new BoundingBox(24, 24, 16, 16)); // matches fixture output
        }
        ModelRepository models = new ModelRepository(db);
        try (OnnxYoloDetector det = new OnnxYoloDetector(modelFile, null, 0.25f, 0.45, 1)) {
            var r = new EvaluationService(ds, models, TestSupport.config()).evaluateDetector(det, DatasetManager.VAL, null);
            assertEquals(2, r.tp());
            assertEquals(2, r.fp(), "the fixed 'ruby' prediction is a false positive on each image");
            assertEquals(0, r.fn());
            assertEquals(1.0, r.perClass().get("bobber").ap50(), 1e-9);
        }
        assertEquals(2, models.errorCases(models.evaluations(1).get(0).id(), "FP").size());
    }
}
