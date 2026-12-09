package com.sbvision.intelligence;

import com.sbvision.market.MarketIntelligence;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

class MinionOptimizerTest {

    private MarketIntelligence market;
    private MinionOptimizer optimizer;

    @BeforeEach
    void setUp() {
        market = new MarketIntelligence("");
        optimizer = new MinionOptimizer(market);
    }

    @AfterEach
    void tearDown() { market.close(); }

    @Test
    void allMinionTypesLoaded() {
        assertTrue(optimizer.allMinionTypes().size() >= 20);
    }

    @Test
    void optimizeReturnsResults() {
        List<MinionOptimizer.MinionSetup> setups = optimizer.optimizeAll(5);
        assertFalse(setups.isEmpty());
    }

    @Test
    void higherTierProducesMore() {
        List<MinionOptimizer.MinionSetup> tier1 = optimizer.optimizeAll(1);
        List<MinionOptimizer.MinionSetup> tier10 = optimizer.optimizeAll(10);

        double maxTier1 = tier1.stream().mapToDouble(MinionOptimizer.MinionSetup::itemsPerDay).max().orElse(0);
        double maxTier10 = tier10.stream().mapToDouble(MinionOptimizer.MinionSetup::itemsPerDay).max().orElse(0);
        assertTrue(maxTier10 > maxTier1);
    }

    @Test
    void topMinionsDeduplicatedByMinion() {
        List<MinionOptimizer.MinionSetup> top = optimizer.topMinions(5, 10);
        long uniqueMinions = top.stream().map(MinionOptimizer.MinionSetup::minionId).distinct().count();
        assertEquals(top.size(), uniqueMinions);
    }

    @Test
    void sortedByCoinsPerDay() {
        List<MinionOptimizer.MinionSetup> setups = optimizer.optimizeAll(5);
        for (int i = 1; i < setups.size(); i++) {
            assertTrue(setups.get(i - 1).coinsPerDay() >= setups.get(i).coinsPerDay());
        }
    }

    @Test
    void fuelIncreasesItemsPerDay() {
        List<MinionOptimizer.MinionSetup> setups = optimizer.optimizeAll(5);
        var noFuel = setups.stream()
                .filter(s -> s.minionId().equals("cobblestone") && s.fuel().equals("NONE"))
                .findFirst();
        var anyFuel = setups.stream()
                .filter(s -> s.minionId().equals("cobblestone") && !s.fuel().equals("NONE"))
                .findFirst();

        assertTrue(noFuel.isPresent());
        assertTrue(anyFuel.isPresent());
        assertTrue(anyFuel.get().itemsPerDay() > noFuel.get().itemsPerDay(),
                "Fueled minion should produce more items");
    }

    @Test
    void topMinionsRespectLimit() {
        List<MinionOptimizer.MinionSetup> top = optimizer.topMinions(5, 3);
        assertTrue(top.size() <= 3);
    }

    @Test
    void allSetupsHavePositiveItems() {
        List<MinionOptimizer.MinionSetup> setups = optimizer.optimizeAll(5);
        for (var setup : setups) {
            assertTrue(setup.itemsPerDay() > 0);
            assertTrue(setup.coinsPerDay() >= 0);
        }
    }
}
