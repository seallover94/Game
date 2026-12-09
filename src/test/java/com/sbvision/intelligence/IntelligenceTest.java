package com.sbvision.intelligence;

import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.market.MarketIntelligence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class IntelligenceTest {

    private KnowledgeBase knowledge;
    private MarketIntelligence market;
    private MiningIntelligence mining;
    private FishingIntelligence fishing;
    private FarmingIntelligence farming;

    @BeforeEach
    void setUp() {
        knowledge = new KnowledgeBase();
        market = new MarketIntelligence("");
        mining = new MiningIntelligence(knowledge, market);
        fishing = new FishingIntelligence(knowledge, market);
        farming = new FarmingIntelligence(knowledge, market);
    }

    @AfterEach
    void tearDown() {
        market.close();
    }

    // ---- MiningIntelligence tests ----

    @Test
    void miningRecordCollectionTracksStats() {
        mining.recordCollection("mithril", 100);
        mining.recordCollection("mithril", 50);
        mining.recordCollection("ruby", 10);

        assertEquals(150, mining.totalCollected("mithril"));
        assertEquals(10, mining.totalCollected("ruby"));
        assertEquals(0, mining.totalCollected("nonexistent"));
    }

    @Test
    void miningGetStatsReturnsExpectedKeys() {
        mining.recordCollection("mithril", 50);
        Map<String, Object> stats = mining.getStats();

        assertNotNull(stats);
        assertTrue(stats.containsKey("totalCoinsEarned"));
        assertTrue(stats.containsKey("totalMiningXp"));
        assertTrue(stats.containsKey("coinsPerHour"));
        assertTrue(stats.containsKey("xpPerHour"));
        assertTrue(stats.containsKey("resourcesCollected"));
        assertTrue(stats.containsKey("commissionsCompleted"));
    }

    @Test
    void miningCoinsPerHourIsNonNegative() {
        mining.recordCollection("mithril", 1000);
        assertTrue(mining.coinsPerHour() >= 0, "Coins/hr should be non-negative");
    }

    @Test
    void miningXpPerHourIsNonNegative() {
        mining.recordCollection("mithril", 1000);
        assertTrue(mining.xpPerHour() >= 0, "XP/hr should be non-negative");
    }

    @Test
    void miningRecommendReturnsNonEmpty() {
        String recommendation = mining.recommend();
        assertNotNull(recommendation);
        assertFalse(recommendation.isEmpty());
    }

    @Test
    void miningRecommendByLocation() {
        String rec = mining.recommend(MiningIntelligence.MiningLocation.CRYSTAL_HOLLOWS);
        assertNotNull(rec);
        assertFalse(rec.isEmpty());
        assertTrue(rec.contains("Crystal Hollows"));
    }

    @Test
    void miningCommissionTracking() {
        mining.addCommission("mithril", 100);
        assertEquals(0, mining.commissionsCompleted());

        mining.recordCollection("mithril", 50);
        assertEquals(0, mining.commissionsCompleted());

        mining.recordCollection("mithril", 60); // 110 total, commission was 100
        assertEquals(1, mining.commissionsCompleted());
    }

    @Test
    void miningIgnoresNonPositiveAmounts() {
        mining.recordCollection("mithril", 0);
        mining.recordCollection("mithril", -5);
        assertEquals(0, mining.totalCollected("mithril"));
    }

    // ---- FishingIntelligence tests ----

    @Test
    void fishingRecordCollectionTracksStats() {
        fishing.recordCollection("squid", 20);
        fishing.recordCollection("squid", 10);

        assertEquals(30, fishing.totalCaught("squid"));
        assertEquals(0, fishing.totalCaught("nonexistent"));
    }

    @Test
    void fishingRareCatchTracking() {
        fishing.recordRareCatch("Yeti", 1);
        Map<String, Object> stats = fishing.getStats();

        @SuppressWarnings("unchecked")
        Map<String, Long> rareCatches = (Map<String, Long>) stats.get("rareCatches");
        assertNotNull(rareCatches);
        assertEquals(1L, rareCatches.get("Yeti"));
    }

    @Test
    void fishingTrophyFishTracking() {
        fishing.recordTrophyFish("Golden Fish", 2);
        Map<String, Object> stats = fishing.getStats();

        @SuppressWarnings("unchecked")
        Map<String, Long> trophyFish = (Map<String, Long>) stats.get("trophyFish");
        assertNotNull(trophyFish);
        assertEquals(2L, trophyFish.get("Golden Fish"));
    }

    @Test
    void fishingGetStatsReturnsExpectedKeys() {
        fishing.recordCollection("squid", 5);
        Map<String, Object> stats = fishing.getStats();

        assertNotNull(stats);
        assertTrue(stats.containsKey("totalCoinsEarned"));
        assertTrue(stats.containsKey("totalFishingXp"));
        assertTrue(stats.containsKey("coinsPerHour"));
        assertTrue(stats.containsKey("xpPerHour"));
        assertTrue(stats.containsKey("catches"));
        assertTrue(stats.containsKey("totalCasts"));
    }

    @Test
    void fishingCoinsPerHourIsNonNegative() {
        fishing.recordCollection("squid", 100);
        assertTrue(fishing.coinsPerHour() >= 0);
    }

    @Test
    void fishingXpPerHourIsNonNegative() {
        fishing.recordCollection("squid", 100);
        assertTrue(fishing.xpPerHour() >= 0);
    }

    @Test
    void fishingRecommendReturnsNonEmpty() {
        String recommendation = fishing.recommend();
        assertNotNull(recommendation);
        assertFalse(recommendation.isEmpty());
    }

    @Test
    void fishingEffectiveSpeedCalculation() {
        double speed = fishing.effectiveFishingSpeed(
                FishingIntelligence.RodType.ROD_OF_THE_SEA,
                FishingIntelligence.BaitType.WHALE_BAIT);
        // 2.0 * 1.2 = 2.4
        assertEquals(2.4, speed, 0.01);
    }

    // ---- FarmingIntelligence tests ----

    @Test
    void farmingRecordCollectionTracksStats() {
        farming.recordCollection("wheat", 500);
        farming.recordCollection("wheat", 300);
        farming.recordCollection("potato", 200);

        assertEquals(800, farming.totalHarvested("wheat"));
        assertEquals(200, farming.totalHarvested("potato"));
        assertEquals(0, farming.totalHarvested("nonexistent"));
    }

    @Test
    void farmingGetStatsReturnsExpectedKeys() {
        farming.recordCollection("wheat", 100);
        Map<String, Object> stats = farming.getStats();

        assertNotNull(stats);
        assertTrue(stats.containsKey("totalCoinsEarned"));
        assertTrue(stats.containsKey("totalFarmingXp"));
        assertTrue(stats.containsKey("coinsPerHour"));
        assertTrue(stats.containsKey("xpPerHour"));
        assertTrue(stats.containsKey("cropsHarvested"));
        assertTrue(stats.containsKey("farmingFortune"));
        assertTrue(stats.containsKey("fortuneMultiplier"));
        assertTrue(stats.containsKey("gardenMilestones"));
    }

    @Test
    void farmingCoinsPerHourIsNonNegative() {
        farming.recordCollection("wheat", 1000);
        assertTrue(farming.coinsPerHour() >= 0);
    }

    @Test
    void farmingXpPerHourIsNonNegative() {
        farming.recordCollection("wheat", 1000);
        assertTrue(farming.xpPerHour() >= 0);
    }

    @Test
    void farmingRecommendReturnsNonEmpty() {
        String recommendation = farming.recommend();
        assertNotNull(recommendation);
        assertFalse(recommendation.isEmpty());
    }

    @Test
    void farmingFortuneMultiplier() {
        assertEquals(1.0, farming.fortuneMultiplier(), 0.01); // default 100
        farming.setFarmingFortune(200.0);
        assertEquals(2.0, farming.fortuneMultiplier(), 0.01);
        assertEquals(200.0, farming.farmingFortune(), 0.01);
    }

    @Test
    void farmingContestTracking() {
        farming.recordContestParticipation(true);
        farming.recordContestParticipation(false);
        farming.recordContestParticipation(true);

        Map<String, Object> stats = farming.getStats();
        assertEquals(3L, stats.get("contestsParticipated"));
        assertEquals(2L, stats.get("contestMedals"));
    }

    @Test
    void farmingGardenMilestoneProgress() {
        farming.recordCollection("wheat", 500);
        farming.recordCollection("wheat", 300);

        Map<String, Object> stats = farming.getStats();
        @SuppressWarnings("unchecked")
        Map<String, Integer> milestones = (Map<String, Integer>) stats.get("gardenMilestones");
        assertEquals(800, milestones.get("wheat"));
    }

    // ---- Cross-module tests ----

    @Test
    void allModulesCoinsEarnedReflectsMarketPrices() {
        // mithril sell price is 8.0
        mining.recordCollection("mithril", 100);
        Map<String, Object> miningStats = mining.getStats();
        assertEquals(800L, miningStats.get("totalCoinsEarned"));

        // wheat sell price is 4.0
        farming.recordCollection("wheat", 100);
        Map<String, Object> farmingStats = farming.getStats();
        assertEquals(400L, farmingStats.get("totalCoinsEarned"));
    }

    @Test
    void allModulesXpEarnedReflectsKnowledgeBase() {
        // mithril xpPerUnit is 4.0
        mining.recordCollection("mithril", 100);
        Map<String, Object> miningStats = mining.getStats();
        assertEquals(400L, miningStats.get("totalMiningXp"));

        // wheat xpPerUnit is 1.0
        farming.recordCollection("wheat", 100);
        Map<String, Object> farmingStats = farming.getStats();
        assertEquals(100L, farmingStats.get("totalFarmingXp"));
    }
}
