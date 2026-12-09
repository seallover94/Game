package com.sbvision.brain;

import com.sbvision.database.Database;
import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.market.MarketIntelligence;
import com.sbvision.memory.MemoryStore;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.ActivityEvidence;
import com.sbvision.recognition.ActivityState;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.strategy.Objective;
import com.sbvision.strategy.StrategyManager;
import com.sbvision.vision.HudInfo;
import com.sbvision.vision.MotionInfo;
import com.sbvision.world.PlayerLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class AiBrainTest {

    private Database db;
    private MemoryStore memory;
    private StrategyManager strategyManager;
    private AiBrain brain;

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
        memory = new MemoryStore(db);
        KnowledgeBase knowledge = new KnowledgeBase();
        MarketIntelligence market = new MarketIntelligence("");
        strategyManager = new StrategyManager(knowledge, market, memory);
        brain = new AiBrain(strategyManager, memory);
    }

    @AfterEach
    void tearDown() {
        brain.close();
        db.close();
    }

    @Test
    void startsInIdleState() {
        assertEquals(AiBrain.State.IDLE, brain.state());
    }

    @Test
    void startTransitionsToRunning() {
        brain.start();
        assertEquals(AiBrain.State.RUNNING, brain.state());
    }

    @Test
    void pauseTransitionsToPaused() {
        brain.start();
        brain.pause();
        assertEquals(AiBrain.State.PAUSED, brain.state());
    }

    @Test
    void stopTransitionsToIdle() {
        brain.start();
        brain.stop();
        assertEquals(AiBrain.State.IDLE, brain.state());
    }

    @Test
    void stopFromPausedGoesToIdle() {
        brain.start();
        brain.pause();
        brain.stop();
        assertEquals(AiBrain.State.IDLE, brain.state());
    }

    @Test
    void resumeFromPaused() {
        brain.start();
        brain.pause();
        assertEquals(AiBrain.State.PAUSED, brain.state());
        brain.start();
        assertEquals(AiBrain.State.RUNNING, brain.state());
    }

    @Test
    void setObjectiveUpdatesObjective() {
        brain.setObjective(Objective.MAX_XP_PER_HOUR);
        assertEquals(Objective.MAX_XP_PER_HOUR, brain.objective());
    }

    @Test
    void defaultObjectiveIsMaxCoins() {
        assertEquals(Objective.MAX_COINS_PER_HOUR, brain.objective());
    }

    @Test
    void observeStoresLatestObservation() {
        RecognitionResult result = makeMiningResult();
        brain.observe(result);
        // The observation is stored; brain should be able to process it when running.
        // We verify indirectly: no exception thrown, and brain can start after observation.
        brain.start();
        assertEquals(AiBrain.State.RUNNING, brain.state());
    }

    @Test
    void decisionMadeAfterObservationAndTick() throws InterruptedException {
        brain.observe(makeMiningResult());
        brain.start();
        // Allow at least one tick cycle (1 second interval)
        Thread.sleep(2500);
        assertNotNull(brain.activeStrategy(), "Should have chosen a strategy after ticking");
        assertTrue(brain.confidence() >= 0, "Confidence should be non-negative");
        assertNotNull(brain.lastDecisionTime(), "Decision time should be set");
    }

    @Test
    void recentDecisionsPopulateAfterTicks() throws InterruptedException {
        brain.observe(makeMiningResult());
        brain.start();
        Thread.sleep(2500);
        assertFalse(brain.recentDecisions().isEmpty(), "Should have at least one recent decision");
    }

    @Test
    void noStrategyBeforeFirstTick() {
        assertNull(brain.activeStrategy());
        assertEquals("Not started", brain.lastDecisionReason());
    }

    @Test
    void closeStopsBrain() {
        brain.start();
        brain.close();
        assertEquals(AiBrain.State.IDLE, brain.state());
    }

    private RecognitionResult makeMiningResult() {
        ActivityState state = new ActivityState(Activity.MINING, 0.9,
                Map.of(Activity.MINING, 0.9, Activity.IDLE, 0.1), false, 10, "mining detected");
        PlayerLocation location = new PlayerLocation("Dwarven Mines", "Mining", 0.95, null, null, null);
        return new RecognitionResult(1, Instant.now(), "test", state,
                Map.of(), List.of(), List.of(), null, null, 5.0, false, null,
                location, null);
    }
}
