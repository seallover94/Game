package com.sbvision.knowledge;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class KnowledgeBaseTest {

    private KnowledgeBase kb;

    @BeforeEach
    void setUp() {
        kb = new KnowledgeBase();
    }

    @Test
    void loadDefaultsPopulatesItems() {
        assertTrue(kb.totalItems() > 0, "Default items should be loaded");
    }

    @Test
    void hasMiningResources() {
        assertFalse(kb.miningResources().isEmpty(), "Mining resources should not be empty");
        assertTrue(kb.miningResources().containsKey("mithril"), "Should contain mithril");
        assertTrue(kb.miningResources().containsKey("titanium"), "Should contain titanium");
        assertTrue(kb.miningResources().containsKey("ruby"), "Should contain ruby");
        assertTrue(kb.miningResources().containsKey("hard_stone"), "Should contain hard_stone");
        assertTrue(kb.miningResources().containsKey("glacite"), "Should contain glacite");
    }

    @Test
    void miningResourcesHaveCorrectCategory() {
        for (SkyBlockItem item : kb.miningResources().values()) {
            assertTrue(item.category() == SkyBlockItem.Category.ORE
                            || item.category() == SkyBlockItem.Category.GEMSTONE,
                    item.name() + " should be ORE or GEMSTONE");
        }
    }

    @Test
    void hasFarmingCrops() {
        assertFalse(kb.farmingCrops().isEmpty(), "Farming crops should not be empty");
        assertTrue(kb.farmingCrops().containsKey("wheat"), "Should contain wheat");
        assertTrue(kb.farmingCrops().containsKey("carrot"), "Should contain carrot");
        assertTrue(kb.farmingCrops().containsKey("potato"), "Should contain potato");
        assertTrue(kb.farmingCrops().containsKey("nether_wart"), "Should contain nether_wart");
        assertTrue(kb.farmingCrops().containsKey("pumpkin"), "Should contain pumpkin");
    }

    @Test
    void farmingCropsAreCropCategory() {
        for (SkyBlockItem item : kb.farmingCrops().values()) {
            assertEquals(SkyBlockItem.Category.CROP, item.category(),
                    item.name() + " should be CROP category");
        }
    }

    @Test
    void hasFishingLocations() {
        assertFalse(kb.fishingLocations().isEmpty(), "Fishing locations should not be empty");
        assertTrue(kb.fishingLocations().containsKey("Hub Lake"), "Should contain Hub Lake");
        assertTrue(kb.fishingLocations().containsKey("Crimson Isle"), "Should contain Crimson Isle");
        assertTrue(kb.fishingLocations().containsKey("Jerry's Workshop"), "Should contain Jerry's Workshop");
    }

    @Test
    void fishingLocationsHavePositiveRates() {
        for (FishingLocationInfo info : kb.fishingLocations().values()) {
            assertTrue(info.estimatedCoinsPerHour() > 0,
                    info.name() + " should have positive coins/hr");
            assertTrue(info.estimatedXpPerHour() > 0,
                    info.name() + " should have positive xp/hr");
        }
    }

    @Test
    void fishingLocationsHaveCreatures() {
        for (FishingLocationInfo info : kb.fishingLocations().values()) {
            assertFalse(info.creatures().isEmpty(),
                    info.name() + " should have at least one creature");
        }
    }

    @Test
    void hasLocations() {
        assertFalse(kb.locations().isEmpty(), "Locations should not be empty");
        assertTrue(kb.locations().containsKey("hub"), "Should contain hub");
        assertTrue(kb.locations().containsKey("dwarven_mines"), "Should contain dwarven_mines");
        assertTrue(kb.locations().containsKey("crystal_hollows"), "Should contain crystal_hollows");
        assertTrue(kb.locations().containsKey("garden"), "Should contain garden");
    }

    @Test
    void locationsHaveActivities() {
        for (SkyBlockLocation loc : kb.locations().values()) {
            assertFalse(loc.availableActivities().isEmpty(),
                    loc.name() + " should have at least one activity");
        }
    }

    @Test
    void itemLookupByIdWorks() {
        assertTrue(kb.item("mithril").isPresent(), "Should find mithril by id");
        assertEquals("Mithril", kb.item("mithril").get().name());
        assertTrue(kb.item("nonexistent").isEmpty(), "Missing item should return empty");
    }

    @Test
    void miningResourcesAlsoInAllItems() {
        for (String id : kb.miningResources().keySet()) {
            assertTrue(kb.item(id).isPresent(),
                    id + " should be in allItems too");
        }
    }

    @Test
    void farmingCropsAlsoInAllItems() {
        for (String id : kb.farmingCrops().keySet()) {
            assertTrue(kb.item(id).isPresent(),
                    id + " should be in allItems too");
        }
    }

    @Test
    void totalItemCountIncludesMiningAndFarming() {
        int expected = kb.miningResources().size() + kb.farmingCrops().size();
        assertTrue(kb.totalItems() >= expected,
                "Total items should be at least mining + farming count");
    }
}
