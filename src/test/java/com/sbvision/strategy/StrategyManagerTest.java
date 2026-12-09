package com.sbvision.strategy;

import com.sbvision.brain.GameSituation;
import com.sbvision.database.Database;
import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.market.MarketIntelligence;
import com.sbvision.memory.MemoryStore;
import com.sbvision.recognition.Activity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class StrategyManagerTest {

    private Database db;
    private MemoryStore memory;
    private KnowledgeBase knowledge;
    private MarketIntelligence market;
    private StrategyManager manager;

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
        memory = new MemoryStore(db);
        knowledge = new KnowledgeBase();
        market = new MarketIntelligence("");
        manager = new StrategyManager(knowledge, market, memory);
    }

    @AfterEach
    void tearDown() {
        market.close();
        db.close();
    }

    @Test
    void evaluateReturnsNonEmptyList() {
        List<Strategy> strategies = manager.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        assertFalse(strategies.isEmpty(), "Should produce at least one strategy");
    }

    @Test
    void evaluateIncludesMiningStrategies() {
        List<Strategy> strategies = manager.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        boolean hasMining = strategies.stream().anyMatch(s -> s.activity() == Activity.MINING);
        assertTrue(hasMining, "Should include mining strategies");
    }

    @Test
    void evaluateIncludesFishingStrategies() {
        List<Strategy> strategies = manager.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        boolean hasFishing = strategies.stream().anyMatch(s -> s.activity() == Activity.FISHING);
        assertTrue(hasFishing, "Should include fishing strategies");
    }

    @Test
    void evaluateIncludesFarmingStrategies() {
        List<Strategy> strategies = manager.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        boolean hasFarming = strategies.stream().anyMatch(s -> s.activity() == Activity.FARMING);
        assertTrue(hasFarming, "Should include farming strategies");
    }

    @Test
    void strategiesAreSortedByScoreDescending() {
        List<Strategy> strategies = manager.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        for (int i = 1; i < strategies.size(); i++) {
            double prevScore = strategies.get(i - 1).estimatedCoinsPerHour() * strategies.get(i - 1).confidence();
            double currScore = strategies.get(i).estimatedCoinsPerHour() * strategies.get(i).confidence();
            assertTrue(prevScore >= currScore,
                    "Strategies should be sorted by score descending");
        }
    }

    @Test
    void recommendReturnsTopStrategy() {
        Strategy top = manager.recommend(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        assertNotNull(top);
        assertNotEquals("idle", top.name(), "With default knowledge, should not recommend idle");
    }

    @Test
    void allStrategiesHavePositiveEstimates() {
        List<Strategy> strategies = manager.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        for (Strategy s : strategies) {
            assertTrue(s.estimatedCoinsPerHour() >= 0,
                    s.name() + " should have non-negative coins/hr");
            assertTrue(s.estimatedXpPerHour() >= 0,
                    s.name() + " should have non-negative xp/hr");
        }
    }

    @Test
    void allStrategiesHaveNames() {
        List<Strategy> strategies = manager.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        for (Strategy s : strategies) {
            assertNotNull(s.name(), "Strategy name should not be null");
            assertFalse(s.name().isBlank(), "Strategy name should not be blank");
        }
    }

    @Test
    void allStrategiesHaveReasoningAndLocation() {
        List<Strategy> strategies = manager.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        for (Strategy s : strategies) {
            assertNotNull(s.reasoning(), "Strategy should have reasoning");
            assertNotNull(s.location(), "Strategy should have a location");
        }
    }

    @Test
    void differentObjectivesCanChangeRanking() {
        List<Strategy> coinsRanked = manager.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        List<Strategy> xpRanked = manager.evaluate(Objective.MAX_XP_PER_HOUR, GameSituation.unknown());
        // Both should return strategies but potentially in different order.
        assertFalse(coinsRanked.isEmpty());
        assertFalse(xpRanked.isEmpty());
    }

    @Test
    void recommendAlwaysReturnsStrategy() {
        Strategy rec = manager.recommend(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        assertNotNull(rec, "Recommend should always return a strategy");
    }
}
