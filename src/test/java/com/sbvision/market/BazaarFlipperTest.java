package com.sbvision.market;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

class BazaarFlipperTest {

    private MarketIntelligence market;
    private BazaarFlipper flipper;

    @BeforeEach
    void setUp() {
        market = new MarketIntelligence("");
        flipper = new BazaarFlipper(market);
    }

    @AfterEach
    void tearDown() { market.close(); }

    @Test
    void findsOpportunitiesFromEstimatedPrices() {
        List<BazaarFlipper.FlipOpportunity> flips = flipper.findOpportunities();
        assertNotNull(flips);
    }

    @Test
    void highMarginItemDetected() {
        market.updatePrice("test_item", 100, 150, 50000, 50000, MarketData.DataSource.BAZAAR_API);
        flipper.setMinProfitMargin(0.01);
        flipper.setMinVolumePerDay(100);

        List<BazaarFlipper.FlipOpportunity> flips = flipper.findOpportunities();
        var testFlip = flips.stream().filter(f -> f.itemId().equals("test_item")).findFirst();
        assertTrue(testFlip.isPresent());
        assertEquals(50, testFlip.get().spread(), 0.01);
        assertTrue(testFlip.get().marginPercent() > 0.4);
    }

    @Test
    void lowMarginItemFiltered() {
        market.updatePrice("low_margin", 100, 101, 50000, 50000, MarketData.DataSource.BAZAAR_API);
        flipper.setMinProfitMargin(0.05);

        List<BazaarFlipper.FlipOpportunity> flips = flipper.findOpportunities();
        assertTrue(flips.stream().noneMatch(f -> f.itemId().equals("low_margin")));
    }

    @Test
    void lowVolumeItemFiltered() {
        market.updatePrice("low_vol", 100, 200, 10, 10, MarketData.DataSource.BAZAAR_API);
        flipper.setMinVolumePerDay(1000);

        List<BazaarFlipper.FlipOpportunity> flips = flipper.findOpportunities();
        assertTrue(flips.stream().noneMatch(f -> f.itemId().equals("low_vol")));
    }

    @Test
    void topFlipsRespectLimit() {
        for (int i = 0; i < 10; i++) {
            market.updatePrice("item_" + i, 100, 200 + i * 50, 50000, 50000, MarketData.DataSource.BAZAAR_API);
        }
        flipper.setMinProfitMargin(0.01);
        flipper.setMinVolumePerDay(100);

        List<BazaarFlipper.FlipOpportunity> top = flipper.topFlips(3);
        assertTrue(top.size() <= 3);
    }

    @Test
    void bestFlipIsHighestProfit() {
        market.updatePrice("cheap", 10, 20, 100000, 100000, MarketData.DataSource.BAZAAR_API);
        market.updatePrice("expensive", 1000, 2000, 100000, 100000, MarketData.DataSource.BAZAAR_API);
        flipper.setMinProfitMargin(0.01);
        flipper.setMinVolumePerDay(100);

        var best = flipper.bestFlip();
        assertTrue(best.isPresent());
        assertTrue(best.get().estimatedProfitPerHour() > 0);
    }

    @Test
    void budgetLimitsQuantity() {
        flipper.setBudget(500);
        market.updatePrice("pricey", 1000, 2000, 100000, 100000, MarketData.DataSource.BAZAAR_API);
        flipper.setMinProfitMargin(0.01);
        flipper.setMinVolumePerDay(100);

        List<BazaarFlipper.FlipOpportunity> flips = flipper.findOpportunities();
        // Can't afford even 1 at buy price 1000 with budget 500
        assertTrue(flips.stream().noneMatch(f -> f.itemId().equals("pricey")));
    }

    @Test
    void sortedByProfitPerHour() {
        List<BazaarFlipper.FlipOpportunity> flips = flipper.findOpportunities();
        for (int i = 1; i < flips.size(); i++) {
            assertTrue(flips.get(i - 1).estimatedProfitPerHour() >= flips.get(i).estimatedProfitPerHour());
        }
    }
}
