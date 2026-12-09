package com.sbvision.market;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link HypixelApiFetcher}.
 * These tests verify construction, ID mapping, and lifecycle — they never
 * call the real Hypixel API.
 */
class HypixelApiFetcherTest {

    private MarketIntelligence market;
    private HypixelApiFetcher fetcher;

    @AfterEach
    void tearDown() {
        if (fetcher != null) fetcher.close();
        if (market != null) market.close();
    }

    @Test
    void idMappingCoversAllKnowledgeBaseItems() {
        Map<String, String> mapping = HypixelApiFetcher.getIdMapping();

        // Every internal item that MarketIntelligence seeds should be in the mapping
        String[] expectedItems = {
                "mithril", "titanium", "ruby", "jade", "amber", "sapphire",
                "amethyst", "topaz", "hard_stone", "glacite",
                "wheat", "carrot", "potato", "sugar_cane", "nether_wart",
                "pumpkin", "melon", "cactus", "cocoa_beans", "mushroom"
        };

        for (String item : expectedItems) {
            assertTrue(mapping.containsKey(item),
                    "Missing mapping for internal item: " + item);
            assertNotNull(mapping.get(item),
                    "Null Hypixel ID for: " + item);
            assertFalse(mapping.get(item).isBlank(),
                    "Blank Hypixel ID for: " + item);
        }
    }

    @Test
    void idMappingHasNoExtraEntries() {
        Map<String, String> mapping = HypixelApiFetcher.getIdMapping();
        assertEquals(20, mapping.size(), "Expected exactly 20 mapped items");
    }

    @Test
    void idMappingContainsExpectedHypixelIds() {
        Map<String, String> mapping = HypixelApiFetcher.getIdMapping();
        assertEquals("MITHRIL_ORE", mapping.get("mithril"));
        assertEquals("TITANIUM_ORE", mapping.get("titanium"));
        assertEquals("ROUGH_RUBY_GEM", mapping.get("ruby"));
        assertEquals("NETHER_STALK", mapping.get("nether_wart"));
        assertEquals("INK_SACK:3", mapping.get("cocoa_beans"));
        assertEquals("BROWN_MUSHROOM", mapping.get("mushroom"));
        assertEquals("CARROT_ITEM", mapping.get("carrot"));
        assertEquals("POTATO_ITEM", mapping.get("potato"));
    }

    @Test
    void idMappingIsUnmodifiable() {
        Map<String, String> mapping = HypixelApiFetcher.getIdMapping();
        assertThrows(UnsupportedOperationException.class,
                () -> mapping.put("test", "TEST"));
    }

    @Test
    void constructsWithDefaultInterval() {
        market = new MarketIntelligence(null);
        fetcher = new HypixelApiFetcher(market);
        assertFalse(fetcher.isRunning());
    }

    @Test
    void constructsWithCustomInterval() {
        market = new MarketIntelligence(null);
        fetcher = new HypixelApiFetcher(market, 120);
        assertFalse(fetcher.isRunning());
    }

    @Test
    void startAndStopLifecycle() {
        market = new MarketIntelligence(null);
        fetcher = new HypixelApiFetcher(market);

        assertFalse(fetcher.isRunning());

        fetcher.start();
        assertTrue(fetcher.isRunning());

        // Double start is a no-op
        fetcher.start();
        assertTrue(fetcher.isRunning());

        fetcher.stop();
        assertFalse(fetcher.isRunning());

        // Double stop is a no-op
        fetcher.stop();
        assertFalse(fetcher.isRunning());
    }

    @Test
    void startAfterStopRestartsSuccessfully() {
        market = new MarketIntelligence(null);
        fetcher = new HypixelApiFetcher(market);

        fetcher.start();
        assertTrue(fetcher.isRunning());

        fetcher.stop();
        assertFalse(fetcher.isRunning());

        fetcher.start();
        assertTrue(fetcher.isRunning());
    }

    @Test
    void closeStopsFetcher() {
        market = new MarketIntelligence(null);
        fetcher = new HypixelApiFetcher(market);

        fetcher.start();
        assertTrue(fetcher.isRunning());

        fetcher.close();
        assertFalse(fetcher.isRunning());
    }

    @Test
    void marketIntelligenceStartAndStopLiveFetching() {
        market = new MarketIntelligence(null);

        // Should not throw
        market.startLiveFetching();

        // Double start should be a no-op
        market.startLiveFetching();

        market.stopLiveFetching();

        // Close after stop should be safe
        market.close();
    }
}
