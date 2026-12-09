package com.sbvision.database;

import com.sbvision.TestSupport;
import com.sbvision.analytics.ActivityStatistics;
import com.sbvision.models.ModelDescriptor;
import com.sbvision.models.ModelMetadata;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.ActivityEvidence;
import com.sbvision.recognition.ActivityState;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.recognition.VisionEvent;
import com.sbvision.vision.BoundingBox;
import com.sbvision.vision.HudInfo;
import com.sbvision.vision.MotionInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class DatabaseTest {
    private Database db;

    @BeforeEach void open() { TestSupport.init(); db = Database.inMemory(); }
    @AfterEach void close() { db.close(); }

    public static RecognitionResult result(long seq, Activity a, double conf, Instant ts, List<VisionEvent> events) {
        Map<Activity, ActivityEvidence> ev = new EnumMap<>(Activity.class);
        for (Activity x : Activity.RECOGNISED) {
            ev.put(x, new ActivityEvidence(x, x == a ? conf : 0.1, Map.of(), List.of(), List.of(), ""));
        }
        return new RecognitionResult(seq, ts, "test", new ActivityState(a, conf, Map.of(), false, 1, "t"), ev, List.of(),
                events, MotionInfo.NONE, HudInfo.EMPTY, 5.0, false, null);
    }

    @Test
    void schemaIsMigrated() {
        assertEquals(2, db.schemaVersion());
    }

    @Test
    void fileDatabaseSurvivesReopen(@TempDir Path dir) {
        Path f = dir.resolve("sub/x.db");
        try (Database d = Database.open(f)) {
            new RecognitionRepository(d).insertBatch(List.of(result(1, Activity.MINING, 0.8, Instant.now(), List.of())));
        }
        try (Database d = Database.open(f)) {
            assertEquals(2, d.schemaVersion());
            assertEquals(1, new RecognitionRepository(d).countRecognitions());
        }
    }

    @Test
    void recognitionHistoryEventsAndSessions() {
        RecognitionRepository repo = new RecognitionRepository(db);
        Instant t0 = Instant.parse("2026-01-01T00:00:00Z");
        VisionEvent ev = new VisionEvent("BOBBER_DIP", Activity.FISHING, 0.7, "d", t0);
        repo.insertBatch(List.of(result(1, Activity.FISHING, 0.8, t0, List.of(ev)), result(2, Activity.MINING, 0.6, t0.plusSeconds(1), List.of())));
        repo.insertEvents(List.of(ev, ev));
        repo.insertSession(new ActivityStatistics.Session(Activity.FISHING, t0, t0.plusSeconds(60), 0.8, 600));
        repo.insertSession(new ActivityStatistics.Session(Activity.FISHING, t0, t0.plusSeconds(30), 0.8, 300));

        List<RecognitionRepository.HistoryRow> h = repo.recentHistory(10);
        assertEquals(2, h.size());
        assertEquals(Activity.MINING, h.get(0).activity(), "most recent first");
        assertEquals(0.8, h.get(1).fishing(), 1e-9);
        assertEquals(Map.of("BOBBER_DIP", 2L), repo.eventCounts());
        assertEquals(90_000L, repo.totalMillisPerActivity().get("FISHING"));
        assertEquals(1, repo.pruneOlderThan(t0.plusMillis(500)));
        assertEquals(1, repo.countRecognitions());
    }

    @Test
    void transactionRollsBackOnFailure() {
        RecognitionRepository repo = new RecognitionRepository(db);
        assertThrows(DatabaseException.class, () -> db.inTransaction(c -> {
            try (var s = c.createStatement()) {
                s.executeUpdate("INSERT INTO events(ts, type) VALUES (1, 'X')");
                s.executeUpdate("INSERT INTO no_such_table VALUES (1)");
            }
            return null;
        }));
        assertTrue(repo.eventCounts().isEmpty());
    }

    @Test
    void datasetImagesAndAnnotations() {
        DatasetRepository repo = new DatasetRepository(db);
        long id = repo.insertImage("images/a.png", "abc", 100, 50, "MINING", "train", "test", null);
        repo.addAnnotation(id, "ruby", new BoundingBox(0.1, 0.1, 0.2, 0.2));
        assertThrows(IllegalArgumentException.class, () -> repo.addAnnotation(id, "x", new BoundingBox(0.9, 0.9, 0.5, 0.5)));
        assertEquals(1, repo.annotations(id).size());
        assertEquals(List.of("ruby"), repo.distinctAnnotationLabels());
        assertTrue(repo.findBySha("abc").isPresent());
        repo.updateSplit(id, "val");
        assertEquals(Map.of("val/MINING", 1), repo.counts());
        repo.deleteImage(id);
        assertEquals(0, repo.annotationCount(), "annotations cascade-deleted");
        assertThrows(DatabaseException.class, () -> {
            repo.insertImage("p", "s", 1, 1, null, "train", null, null);
            repo.insertImage("p", "s", 1, 1, null, "train", null, null); // unique path
        });
    }

    @Test
    void modelVersionsAndEvaluationsWithErrorCases() {
        ModelRepository repo = new ModelRepository(db);
        ModelMetadata meta = new ModelMetadata();
        meta.version = "2";
        meta.labels = List.of("bobber");
        ModelDescriptor d = new ModelDescriptor(Path.of("models/m.onnx"), meta, "f00d", 1234);
        long id = repo.register(d);
        assertEquals(id, repo.register(d), "idempotent");
        long id2 = repo.register(new ModelDescriptor(Path.of("models/m.onnx"), meta, "beef", 1234));
        assertNotEquals(id, id2, "new checksum => new version");
        repo.setActive(id2);
        assertEquals(id2, repo.active().orElseThrow().id());
        repo.setActive(id);
        assertEquals(1, repo.versions().stream().filter(ModelRepository.ModelVersionRow::active).count());

        long evalId = repo.saveEvaluation(new ModelRepository.EvaluationRow(0, id, "detection", "val", 0.5, 0.4, 0.44, 0.3, 0,
                        4, 4, 6, "{}", Instant.now()),
                List.of(new ModelRepository.ErrorCaseRow(0, null, "FP", "bobber", "bobber", 0.6, "{}"),
                        new ModelRepository.ErrorCaseRow(0, null, "FN", "bobber", null, 0, "{}")));
        assertEquals(1, repo.evaluations(10).size());
        assertEquals(2, repo.errorCases(evalId, null).size());
        assertEquals(1, repo.errorCases(evalId, "FN").size());
    }

    @Test
    void asyncRecorderPersistsSampledResultsAndSessions() {
        RecognitionRepository repo = new RecognitionRepository(db);
        ActivityStatistics stats = new ActivityStatistics(10);
        try (AsyncRecognitionRecorder rec = new AsyncRecognitionRecorder(repo, stats, 5)) {
            Instant t = Instant.now();
            for (int i = 0; i < 20; i++) rec.onResult(result(i, Activity.FARMING, 0.9, t.plusMillis(i * 100L), List.of()));
            for (int i = 20; i < 25; i++) rec.onResult(result(i, Activity.MINING, 0.9, t.plusMillis(i * 100L), List.of()));
            assertTrue(rec.flush(3000));
            long n = repo.countRecognitions();
            assertTrue(n >= 5 && n <= 8, "sampled, not every frame: " + n);
            assertEquals(1, repo.totalMillisPerActivity().size(), "closed FARMING session persisted");
            assertEquals(0, rec.droppedCount());
        }
        assertEquals(2000L, stats.millisPerActivity().get(Activity.FARMING));
    }
}
