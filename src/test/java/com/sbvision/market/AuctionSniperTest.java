package com.sbvision.market;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AuctionSniperTest {

    private MarketIntelligence market;
    private AuctionSniper sniper;

    @BeforeEach
    void setUp() {
        market = new MarketIntelligence(null);
        sniper = new AuctionSniper(market);
    }

    @Test
    void findUnderpricedBINAuction() {
        market.updatePrice("aspect_of_the_dragons", 5_000_000, 4_500_000, 100, 100, MarketData.DataSource.ESTIMATED);
        var auctions = List.of(
                new AuctionSniper.RawAuction("abc", "Aspect of the Dragons", "aspect_of_the_dragons",
                        2_000_000, true, "LEGENDARY")
        );
        var snipes = sniper.scanAuctions(auctions);
        assertEquals(1, snipes.size());
        assertTrue(snipes.get(0).profitPercent() > 100);
        assertTrue(snipes.get(0).isProfitable());
    }

    @Test
    void skipNonBINAuctions() {
        var auctions = List.of(
                new AuctionSniper.RawAuction("abc", "Some Item", "some_item", 100, false, "RARE")
        );
        var snipes = sniper.scanAuctions(auctions);
        assertTrue(snipes.isEmpty());
    }

    @Test
    void skipOverBudget() {
        sniper.setMaxBudget(1_000_000);
        market.updatePrice("expensive", 50_000_000, 40_000_000, 10, 10, MarketData.DataSource.ESTIMATED);
        var auctions = List.of(
                new AuctionSniper.RawAuction("abc", "Expensive Item", "expensive",
                        2_000_000, true, "LEGENDARY")
        );
        var snipes = sniper.scanAuctions(auctions);
        assertTrue(snipes.isEmpty());
    }

    @Test
    void skipLowProfitMargin() {
        sniper.setMinProfitPercent(50);
        market.updatePrice("cheap", 1100, 1000, 10, 10, MarketData.DataSource.ESTIMATED);
        var auctions = List.of(
                new AuctionSniper.RawAuction("abc", "Cheap Item", "cheap", 1000, true, "COMMON")
        );
        var snipes = sniper.scanAuctions(auctions);
        assertTrue(snipes.isEmpty());
    }

    @Test
    void tierBasedEstimation() {
        var auctions = List.of(
                new AuctionSniper.RawAuction("abc", "Unknown Epic", "unknown_epic",
                        50_000, true, "EPIC")
        );
        sniper.setMinProfitPercent(10);
        var snipes = sniper.scanAuctions(auctions);
        assertEquals(1, snipes.size());
        assertEquals(200_000, snipes.get(0).estimatedValue());
    }

    @Test
    void filterMatchesItemName() {
        sniper.addFilter(new AuctionSniper.SniperFilter("dragon", 10_000_000, 5));
        market.updatePrice("aotd", 5_000_000, 4_000_000, 10, 10, MarketData.DataSource.ESTIMATED);
        var auctions = List.of(
                new AuctionSniper.RawAuction("a", "Aspect of the Dragons", "aotd", 2_000_000, true, "LEGENDARY"),
                new AuctionSniper.RawAuction("b", "Zombie Sword", "zombie_sword", 50_000, true, "EPIC")
        );
        var snipes = sniper.scanAuctions(auctions);
        assertEquals(1, snipes.size());
        assertTrue(snipes.get(0).itemName().contains("Dragons"));
    }

    @Test
    void listenerNotifiedOnSnipe() {
        AtomicInteger count = new AtomicInteger();
        sniper.addListener(snipe -> count.incrementAndGet());
        market.updatePrice("test_item", 100_000, 80_000, 10, 10, MarketData.DataSource.ESTIMATED);
        sniper.scanAuctions(List.of(
                new AuctionSniper.RawAuction("x", "Test Item", "test_item", 20_000, true, "RARE")
        ));
        assertEquals(1, count.get());
    }

    @Test
    void recentSnipesStored() {
        market.updatePrice("item1", 500_000, 400_000, 10, 10, MarketData.DataSource.ESTIMATED);
        sniper.scanAuctions(List.of(
                new AuctionSniper.RawAuction("a", "Item 1", "item1", 100_000, true, "EPIC"),
                new AuctionSniper.RawAuction("b", "Item 1 again", "item1", 150_000, true, "EPIC")
        ));
        assertEquals(2, sniper.getRecentSnipes().size());
        assertEquals(2, sniper.getTopSnipes(10).size());
    }

    @Test
    void topSnipesSortedByProfit() {
        market.updatePrice("high", 1_000_000, 800_000, 10, 10, MarketData.DataSource.ESTIMATED);
        market.updatePrice("low", 500_000, 400_000, 10, 10, MarketData.DataSource.ESTIMATED);
        sniper.setMinProfitPercent(1);
        sniper.scanAuctions(List.of(
                new AuctionSniper.RawAuction("a", "Low Item", "low", 200_000, true, "EPIC"),
                new AuctionSniper.RawAuction("b", "High Item", "high", 100_000, true, "LEGENDARY")
        ));
        var top = sniper.getTopSnipes(10);
        assertEquals(2, top.size());
        assertTrue(top.get(0).profitPercent() > top.get(1).profitPercent());
    }

    @Test
    void startStop() {
        assertFalse(sniper.isRunning());
        sniper.start();
        assertTrue(sniper.isRunning());
        sniper.stop();
        assertFalse(sniper.isRunning());
        sniper.close();
    }
}
