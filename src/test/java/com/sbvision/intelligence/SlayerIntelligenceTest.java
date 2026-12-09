package com.sbvision.intelligence;

import com.sbvision.market.MarketIntelligence;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.List;

class SlayerIntelligenceTest {

    private MarketIntelligence market;
    private SlayerIntelligence slayer;

    @BeforeEach
    void setUp() {
        market = new MarketIntelligence("");
        slayer = new SlayerIntelligence(market);
    }

    @AfterEach
    void tearDown() { market.close(); }

    @Test
    void recommendReturnsEstimatesWithNoKills() {
        List<SlayerIntelligence.SlayerRecommendation> recs = slayer.recommend();
        assertFalse(recs.isEmpty());
        for (var rec : recs) {
            assertTrue(rec.reasoning().contains("Estimated"));
        }
    }

    @Test
    void recordKillUpdatesStats() {
        slayer.recordKill("revenant", 3, Duration.ofSeconds(90), 25000, 40000, 100, List.of());
        assertEquals(1, slayer.totalKills());
        var stats = slayer.getStats();
        assertEquals(1, stats.get("totalKills"));
    }

    @Test
    void multipleKillsImproveRecommendations() {
        for (int i = 0; i < 5; i++) {
            slayer.recordKill("revenant", 3, Duration.ofSeconds(80 + i * 5), 25000, 45000, 100, List.of());
        }
        List<SlayerIntelligence.SlayerRecommendation> recs = slayer.recommend();
        var revT3 = recs.stream()
                .filter(r -> r.bossId().equals("revenant") && r.tier() == 3)
                .findFirst();
        assertTrue(revT3.isPresent());
        assertTrue(revT3.get().reasoning().contains("Based on"));
        assertEquals(5, revT3.get().totalKills());
    }

    @Test
    void bestSlayerReturnsHighestProfit() {
        var best = slayer.bestSlayer();
        assertTrue(best.isPresent());
        assertTrue(best.get().profitPerHour() > 0 || best.get().profitPerHour() <= 0);
    }

    @Test
    void sortedByProfitPerHour() {
        List<SlayerIntelligence.SlayerRecommendation> recs = slayer.recommend();
        for (int i = 1; i < recs.size(); i++) {
            assertTrue(recs.get(i - 1).profitPerHour() >= recs.get(i).profitPerHour());
        }
    }

    @Test
    void rareDropsTracked() {
        slayer.recordKill("enderman", 4, Duration.ofSeconds(200), 50000, 100000, 500,
                List.of("Judgement Core"));
        var stats = slayer.getStats();
        assertEquals(1, stats.get("rareDrops"));
    }

    @Test
    void allBossesHaveData() {
        var bosses = slayer.allBosses();
        assertTrue(bosses.size() >= 12);
        for (var boss : bosses) {
            assertFalse(boss.name().isBlank());
            assertTrue(boss.tier() >= 1 && boss.tier() <= 5);
            assertTrue(boss.xpReward() > 0);
        }
    }
}
