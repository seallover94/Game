package com.sbvision.learning;

import com.sbvision.database.Database;
import com.sbvision.memory.MemoryStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LearningEngineTest {
    private LearningEngine engine;

    @BeforeEach
    void setUp() {
        engine = new LearningEngine(new MemoryStore(Database.inMemory()));
    }

    @Test
    void noDataReturnsDefaultConfidence() {
        assertEquals(1.0, engine.confidenceAdjustment("unknown"));
    }

    @Test
    void recordPredictionAndActual() {
        engine.recordPrediction("mine-ruby", 50000);
        engine.recordActual("mine-ruby", 48000);
        assertEquals(1, engine.totalSamples());
    }

    @Test
    void learningEventsTracked() {
        engine.recordPrediction("mine-ruby", 50000);
        engine.recordActual("mine-ruby", 48000);
        assertEquals(1, engine.recentEvents(10).size());
    }

    @Test
    void confidenceAdjustsAfterEnoughSamples() {
        for (int i = 0; i < 5; i++) {
            engine.recordPrediction("test", 100);
            engine.recordActual("test", 80);
        }
        double adj = engine.confidenceAdjustment("test");
        assertTrue(adj < 1.0, "Should reduce confidence when underperforming");
    }

    @Test
    void outperformanceIncreasesConfidence() {
        for (int i = 0; i < 5; i++) {
            engine.recordPrediction("test", 100);
            engine.recordActual("test", 130);
        }
        double adj = engine.confidenceAdjustment("test");
        assertTrue(adj > 1.0, "Should increase confidence when outperforming");
    }

    @Test
    void identifyInefficiencyNeedsMinSamples() {
        engine.recordPrediction("test", 100);
        engine.recordActual("test", 50);
        assertTrue(engine.identifyInefficiency("test").isEmpty(), "Need at least 5 samples");
    }

    @Test
    void identifyUnderperformer() {
        for (int i = 0; i < 6; i++) {
            engine.recordPrediction("bad", 100);
            engine.recordActual("bad", 50);
        }
        assertTrue(engine.identifyInefficiency("bad").isPresent());
    }

    @Test
    void allAdjustmentsReturned() {
        for (int i = 0; i < 4; i++) {
            engine.recordPrediction("a", 100);
            engine.recordActual("a", 90);
            engine.recordPrediction("b", 100);
            engine.recordActual("b", 110);
        }
        var adjs = engine.allConfidenceAdjustments();
        assertEquals(2, adjs.size());
    }
}
