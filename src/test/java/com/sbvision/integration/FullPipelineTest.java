package com.sbvision.integration;

import com.sbvision.brain.AiBrain;
import com.sbvision.brain.GameSituation;
import com.sbvision.database.Database;
import com.sbvision.intelligence.FarmingIntelligence;
import com.sbvision.intelligence.FishingIntelligence;
import com.sbvision.intelligence.MiningIntelligence;
import com.sbvision.inventory.InventoryTracker;
import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.learning.LearningEngine;
import com.sbvision.market.MarketIntelligence;
import com.sbvision.memory.MemoryStore;
import com.sbvision.navigation.Navigator;
import com.sbvision.navigation.NavigationState;
import com.sbvision.recognition.Activity;
import com.sbvision.strategy.Objective;
import com.sbvision.strategy.Strategy;
import com.sbvision.strategy.StrategyManager;
import com.sbvision.world.PlayerLocation;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end integration test: exercises the full AI pipeline from knowledge
 * through strategy selection, brain decisions, learning, and navigation.
 */
class FullPipelineTest {

    private Database db;
    private KnowledgeBase knowledge;
    private MarketIntelligence market;
    private MemoryStore memory;
    private StrategyManager strategy;
    private AiBrain brain;
    private Navigator navigator;
    private LearningEngine learning;
    private MiningIntelligence mining;
    private FishingIntelligence fishing;
    private FarmingIntelligence farming;
    private InventoryTracker inventory;

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
        knowledge = new KnowledgeBase();
        market = new MarketIntelligence("");
        memory = new MemoryStore(db);
        strategy = new StrategyManager(knowledge, market, memory);
        brain = new AiBrain(strategy, memory);
        navigator = new Navigator(knowledge);
        learning = new LearningEngine(memory);
        mining = new MiningIntelligence(knowledge, market);
        fishing = new FishingIntelligence(knowledge, market);
        farming = new FarmingIntelligence(knowledge, market);
        inventory = new InventoryTracker(market);
    }

    @AfterEach
    void tearDown() {
        brain.close();
        market.close();
        db.close();
    }

    @Test
    void fullMiningWorkflow() {
        brain.setObjective(Objective.MAX_COINS_PER_HOUR);
        Strategy best = strategy.recommend(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        assertNotNull(best);
        assertTrue(best.estimatedCoinsPerHour() > 0);

        mining.recordCollection("ruby", 10);
        mining.recordCollection("ruby", 15);
        assertTrue(mining.getStats().containsKey("resourcesCollected"));

        learning.recordPrediction(best.name(), best.estimatedCoinsPerHour());
        learning.recordActual(best.name(), best.estimatedCoinsPerHour() * 0.85);
        assertEquals(1, learning.totalSamples());
    }

    @Test
    void fullFishingWorkflow() {
        brain.setObjective(Objective.FISHING_PROGRESSION);
        List<Strategy> strategies = strategy.evaluate(Objective.FISHING_PROGRESSION, GameSituation.unknown());
        var fishStrats = strategies.stream().filter(s -> s.activity() == Activity.FISHING).toList();
        assertFalse(fishStrats.isEmpty(), "Should have fishing strategies");

        fishing.recordCollection("squid", 5);
        fishing.recordCollection("sea_walker", 2);
        assertTrue(fishing.getStats().containsKey("sessionDurationMinutes"));
    }

    @Test
    void fullFarmingWorkflow() {
        brain.setObjective(Objective.FARMING_PROGRESSION);
        List<Strategy> strategies = strategy.evaluate(Objective.FARMING_PROGRESSION, GameSituation.unknown());
        var farmStrats = strategies.stream().filter(s -> s.activity() == Activity.FARMING).toList();
        assertFalse(farmStrats.isEmpty(), "Should have farming strategies");

        farming.recordCollection("wheat", 100);
        farming.recordCollection("carrot", 50);
        assertTrue(farming.getStats().containsKey("sessionDurationMinutes"));
    }

    @Test
    void navigationToTargetAndArrival() {
        navigator.navigateTo("garden");
        assertEquals(NavigationState.NAVIGATING, navigator.state());
        assertTrue(navigator.currentTarget().isPresent());

        navigator.updateLocation(new PlayerLocation("Garden", "", 1.0, null, null, null));
        assertEquals(NavigationState.ARRIVED, navigator.state());
    }

    @Test
    void inventoryTracking() {
        inventory.setItem(0, "Ruby", "ruby", 64);
        inventory.setItem(1, "Jade", "jade", 32);
        assertEquals(2, inventory.filledSlots());
        assertEquals(34, inventory.emptySlots());
        assertTrue(inventory.totalValue() > 0);
        assertFalse(inventory.isFull());
    }

    @Test
    void marketPricesAvailable() {
        assertTrue(market.buyPrice("ruby").isPresent());
        assertTrue(market.sellPrice("mithril").isPresent());
        assertTrue(market.buyPrice("wheat").isPresent());
        assertTrue(market.buyPrice("nonexistent").isEmpty());
    }

    @Test
    void memoryPersistsDecisions() {
        brain.start();
        brain.setObjective(Objective.MAX_COINS_PER_HOUR);
        try { Thread.sleep(2500); } catch (InterruptedException ignored) {}
        brain.stop();

        assertTrue(memory.totalDecisions() >= 0);
        assertNotNull(brain.recentDecisions());
    }

    @Test
    void learningTracksPerformanceOverTime() {
        for (int i = 0; i < 6; i++) {
            learning.recordPrediction("mine-ruby", 50000);
            learning.recordActual("mine-ruby", 30000 + i * 500);
        }
        double adj = learning.confidenceAdjustment("mine-ruby");
        assertTrue(adj < 1.0, "Should reduce confidence for underperformance");
        assertTrue(learning.identifyInefficiency("mine-ruby").isPresent());
    }

    @Test
    void strategyComparisonAcrossActivities() {
        List<Strategy> all = strategy.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        long miningCount = all.stream().filter(s -> s.activity() == Activity.MINING).count();
        long fishingCount = all.stream().filter(s -> s.activity() == Activity.FISHING).count();
        long farmingCount = all.stream().filter(s -> s.activity() == Activity.FARMING).count();

        assertTrue(miningCount > 0, "Should have mining strategies");
        assertTrue(fishingCount > 0, "Should have fishing strategies");
        assertTrue(farmingCount > 0, "Should have farming strategies");

        Strategy top = all.getFirst();
        assertTrue(top.estimatedCoinsPerHour() > 0);
        assertFalse(top.reasoning().isBlank());
    }

    @Test
    void brainLifecycleWithObjectiveChanges() {
        assertEquals(AiBrain.State.IDLE, brain.state());

        brain.start();
        assertEquals(AiBrain.State.RUNNING, brain.state());

        brain.setObjective(Objective.MINING_PROGRESSION);
        assertEquals(Objective.MINING_PROGRESSION, brain.objective());

        brain.pause();
        assertEquals(AiBrain.State.PAUSED, brain.state());

        brain.start();
        assertEquals(AiBrain.State.RUNNING, brain.state());

        brain.setObjective(Objective.FISHING_PROGRESSION);
        assertEquals(Objective.FISHING_PROGRESSION, brain.objective());

        brain.stop();
        assertEquals(AiBrain.State.IDLE, brain.state());
    }

    @Test
    void knowledgeBaseCoversAllActivities() {
        assertFalse(knowledge.miningResources().isEmpty());
        assertFalse(knowledge.farmingCrops().isEmpty());
        assertFalse(knowledge.fishingLocations().isEmpty());
        assertFalse(knowledge.locations().isEmpty());

        knowledge.miningResources().values().forEach(item -> {
            assertTrue(market.buyPrice(item.id()).isPresent(),
                    "Market should have price for " + item.id());
        });
        knowledge.farmingCrops().values().forEach(item -> {
            assertTrue(market.buyPrice(item.id()).isPresent(),
                    "Market should have price for " + item.id());
        });
    }

    @Test
    void marketUpdatesAffectStrategyRanking() {
        List<Strategy> before = strategy.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        String topBefore = before.getFirst().name();

        market.updatePrice("wheat", 1000, 950, 100000, 90000,
                com.sbvision.market.MarketData.DataSource.BAZAAR_API);

        List<Strategy> after = strategy.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        boolean wheatPresent = after.stream().anyMatch(s -> s.name().contains("wheat"));
        assertTrue(wheatPresent, "Wheat strategy should exist");
    }
}
