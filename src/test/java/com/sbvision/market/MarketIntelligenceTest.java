package com.sbvision.market;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

public class MarketIntelligenceTest {

    private MarketIntelligence market;

    @BeforeEach
    void setUp() {
        market = new MarketIntelligence("");
    }

    @AfterEach
    void tearDown() {
        market.close();
    }

    @Test
    void defaultPricesAreLoaded() {
        assertFalse(market.allPrices().isEmpty(), "Should have default estimated prices");
    }

    @Test
    void buyPriceReturnsValueForKnownItem() {
        Optional<Double> price = market.buyPrice("mithril");
        assertTrue(price.isPresent(), "Should have buy price for mithril");
        assertEquals(10.0, price.get(), 0.01);
    }

    @Test
    void sellPriceReturnsValueForKnownItem() {
        Optional<Double> price = market.sellPrice("mithril");
        assertTrue(price.isPresent(), "Should have sell price for mithril");
        assertEquals(8.0, price.get(), 0.01);
    }

    @Test
    void unknownItemReturnsEmpty() {
        assertTrue(market.buyPrice("nonexistent_item").isEmpty());
        assertTrue(market.sellPrice("nonexistent_item").isEmpty());
    }

    @Test
    void dataReturnsFullMarketData() {
        Optional<MarketData> data = market.data("ruby");
        assertTrue(data.isPresent());
        assertEquals("ruby", data.get().itemId());
        assertEquals(200.0, data.get().buyPrice(), 0.01);
        assertEquals(170.0, data.get().sellPrice(), 0.01);
        assertEquals(MarketData.DataSource.ESTIMATED, data.get().source());
    }

    @Test
    void estimateProfitCalculatesCorrectly() {
        // sell price of mithril is 8.0
        // collectionRate = 2.0 per second, duration = 1 hour
        double profit = market.estimateProfit("mithril", 2.0, Duration.ofHours(1));
        // expected = 8.0 * 2.0 * 1.0 = 16.0
        assertEquals(16.0, profit, 0.01);
    }

    @Test
    void estimateProfitReturnsZeroForUnknownItem() {
        double profit = market.estimateProfit("nonexistent", 1.0, Duration.ofHours(1));
        assertEquals(0.0, profit, 0.01);
    }

    @Test
    void updatePriceOverridesDefault() {
        market.updatePrice("mithril", 15.0, 12.0, 1000, 800, MarketData.DataSource.BAZAAR_API);
        assertEquals(15.0, market.buyPrice("mithril").orElse(0.0), 0.01);
        assertEquals(12.0, market.sellPrice("mithril").orElse(0.0), 0.01);
        assertEquals(MarketData.DataSource.BAZAAR_API, market.data("mithril").get().source());
    }

    @Test
    void updatePriceAddsNewItem() {
        market.updatePrice("new_item", 100, 80, 500, 300, MarketData.DataSource.MANUAL);
        assertTrue(market.buyPrice("new_item").isPresent());
        assertEquals(100.0, market.buyPrice("new_item").get(), 0.01);
    }

    @Test
    void priceHistoryTracksUpdates() {
        assertTrue(market.priceHistory("mithril").isEmpty(),
                "No history before explicit updates");
        market.updatePrice("mithril", 11.0, 9.0, 0, 0, MarketData.DataSource.BAZAAR_API);
        market.updatePrice("mithril", 12.0, 10.0, 0, 0, MarketData.DataSource.BAZAAR_API);
        assertEquals(2, market.priceHistory("mithril").size());
    }

    @Test
    void spreadCalculation() {
        MarketData data = market.data("ruby").orElseThrow();
        double expectedSpread = 200.0 - 170.0;
        assertEquals(expectedSpread, data.spread(), 0.01);
        assertTrue(data.spreadPercent() > 0);
    }

    @Test
    void allDefaultItemsHaveBuyAndSellPrices() {
        for (MarketData data : market.allPrices().values()) {
            assertTrue(data.buyPrice() > 0, data.itemId() + " should have positive buy price");
            assertTrue(data.sellPrice() >= 0, data.itemId() + " should have non-negative sell price");
            assertTrue(data.buyPrice() >= data.sellPrice(),
                    data.itemId() + " buy should be >= sell");
        }
    }
}
