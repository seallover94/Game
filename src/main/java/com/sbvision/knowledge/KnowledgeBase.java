package com.sbvision.knowledge;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Structured SkyBlock game knowledge: items, locations, resources, requirements.
 * Loads from JSON files and can be expanded at runtime.
 */
public final class KnowledgeBase {
    private static final Logger LOG = LoggerFactory.getLogger(KnowledgeBase.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Map<String, SkyBlockItem> items = new LinkedHashMap<>();
    private final Map<String, SkyBlockItem> miningResources = new LinkedHashMap<>();
    private final Map<String, SkyBlockItem> farmingCrops = new LinkedHashMap<>();
    private final Map<String, FishingLocationInfo> fishingLocations = new LinkedHashMap<>();
    private final Map<String, SkyBlockLocation> locations = new LinkedHashMap<>();
    private final Map<String, EquipmentInfo> equipment = new LinkedHashMap<>();

    public KnowledgeBase() {
        loadDefaults();
    }

    public static KnowledgeBase load(Path dataDir) {
        KnowledgeBase kb = new KnowledgeBase();
        Path itemsFile = dataDir.resolve("items.json");
        if (Files.exists(itemsFile)) {
            try {
                List<SkyBlockItem> loaded = JSON.readValue(itemsFile.toFile(), new TypeReference<>() {});
                loaded.forEach(kb::addItem);
                LOG.info("Loaded {} items from {}", loaded.size(), itemsFile);
            } catch (IOException e) {
                LOG.warn("Failed to load items from {}: {}", itemsFile, e.getMessage());
            }
        }
        return kb;
    }

    private void loadDefaults() {
        // Mining resources
        addMiningResource(new SkyBlockItem("mithril", "Mithril", SkyBlockItem.Category.ORE,
                10.0, 4.0, 0.5, "Dwarven Mines", "Mining 1"));
        addMiningResource(new SkyBlockItem("titanium", "Titanium", SkyBlockItem.Category.ORE,
                50.0, 10.0, 0.15, "Dwarven Mines", "Mining 20"));
        addMiningResource(new SkyBlockItem("ruby", "Ruby", SkyBlockItem.Category.GEMSTONE,
                200.0, 5.0, 0.3, "Crystal Hollows", "Mining 25"));
        addMiningResource(new SkyBlockItem("jade", "Jade", SkyBlockItem.Category.GEMSTONE,
                180.0, 5.0, 0.3, "Crystal Hollows", "Mining 25"));
        addMiningResource(new SkyBlockItem("amber", "Amber", SkyBlockItem.Category.GEMSTONE,
                160.0, 5.0, 0.3, "Crystal Hollows", "Mining 25"));
        addMiningResource(new SkyBlockItem("sapphire", "Sapphire", SkyBlockItem.Category.GEMSTONE,
                220.0, 5.0, 0.25, "Crystal Hollows", "Mining 25"));
        addMiningResource(new SkyBlockItem("amethyst", "Amethyst", SkyBlockItem.Category.GEMSTONE,
                150.0, 5.0, 0.3, "Crystal Hollows", "Mining 25"));
        addMiningResource(new SkyBlockItem("topaz", "Topaz", SkyBlockItem.Category.GEMSTONE,
                190.0, 5.0, 0.28, "Crystal Hollows", "Mining 25"));
        addMiningResource(new SkyBlockItem("hard_stone", "Hard Stone", SkyBlockItem.Category.ORE,
                1.0, 1.0, 2.0, "Crystal Hollows", "Mining 1"));
        addMiningResource(new SkyBlockItem("glacite", "Glacite", SkyBlockItem.Category.ORE,
                30.0, 6.0, 0.4, "Glacite Tunnels", "Mining 30"));

        // Farming crops
        addFarmingCrop(new SkyBlockItem("wheat", "Wheat", SkyBlockItem.Category.CROP,
                6.0, 1.0, 5.0, "Garden", "Farming 1"));
        addFarmingCrop(new SkyBlockItem("carrot", "Carrot", SkyBlockItem.Category.CROP,
                3.0, 1.0, 5.5, "Garden", "Farming 1"));
        addFarmingCrop(new SkyBlockItem("potato", "Potato", SkyBlockItem.Category.CROP,
                3.0, 1.0, 5.5, "Garden", "Farming 1"));
        addFarmingCrop(new SkyBlockItem("sugar_cane", "Sugar Cane", SkyBlockItem.Category.CROP,
                5.0, 2.0, 6.0, "Garden", "Farming 10"));
        addFarmingCrop(new SkyBlockItem("nether_wart", "Nether Wart", SkyBlockItem.Category.CROP,
                4.0, 2.5, 5.0, "Garden", "Farming 15"));
        addFarmingCrop(new SkyBlockItem("pumpkin", "Pumpkin", SkyBlockItem.Category.CROP,
                10.0, 4.0, 3.0, "Garden", "Farming 5"));
        addFarmingCrop(new SkyBlockItem("melon", "Melon", SkyBlockItem.Category.CROP,
                4.0, 1.5, 6.0, "Garden", "Farming 5"));
        addFarmingCrop(new SkyBlockItem("cactus", "Cactus", SkyBlockItem.Category.CROP,
                3.0, 2.0, 4.5, "Garden", "Farming 10"));
        addFarmingCrop(new SkyBlockItem("cocoa_beans", "Cocoa Beans", SkyBlockItem.Category.CROP,
                5.0, 3.0, 4.0, "Garden", "Farming 20"));
        addFarmingCrop(new SkyBlockItem("mushroom", "Mushroom", SkyBlockItem.Category.CROP,
                10.0, 2.0, 3.5, "Garden", "Farming 25"));

        // Fishing locations
        addFishingLocation(new FishingLocationInfo("Hub Lake", 15000, 8000, "Fishing 1",
                List.of("Squid", "Sea Walker", "Night Squid"), List.of()));
        addFishingLocation(new FishingLocationInfo("Jerry's Workshop", 20000, 10000, "Fishing 10",
                List.of("Frozen Steve", "Frosty the Snowman", "Yeti"), List.of("Yeti")));
        addFishingLocation(new FishingLocationInfo("Crystal Hollows Lava", 50000, 15000, "Fishing 25",
                List.of("Lava Pigman", "Lava Flame", "Fire Eel"), List.of("Fire Eel")));
        addFishingLocation(new FishingLocationInfo("Crimson Isle", 80000, 25000, "Fishing 30",
                List.of("Magma Slug", "Moogma", "Lava Leech", "Thunder"), List.of("Thunder")));
        addFishingLocation(new FishingLocationInfo("Spider's Den", 18000, 9000, "Fishing 5",
                List.of("Nurse Shark", "Blue Shark"), List.of()));

        // Locations
        addLocation(new SkyBlockLocation("hub", "Hub", "Main island hub", List.of("Fishing", "NPC shops")));
        addLocation(new SkyBlockLocation("dwarven_mines", "Dwarven Mines", "Mining area", List.of("Mining", "Commissions")));
        addLocation(new SkyBlockLocation("crystal_hollows", "Crystal Hollows", "Gemstone mining", List.of("Mining", "Gemstones")));
        addLocation(new SkyBlockLocation("glacite_tunnels", "Glacite Tunnels", "Glacite mining", List.of("Mining")));
        addLocation(new SkyBlockLocation("garden", "Garden", "Personal farming island", List.of("Farming", "Contests")));
        addLocation(new SkyBlockLocation("crimson_isle", "Crimson Isle", "Lava fishing", List.of("Fishing", "Combat")));
    }

    public void addItem(SkyBlockItem item) {
        items.put(item.id(), item);
    }

    public void addMiningResource(SkyBlockItem item) {
        items.put(item.id(), item);
        miningResources.put(item.id(), item);
    }

    public void addFarmingCrop(SkyBlockItem item) {
        items.put(item.id(), item);
        farmingCrops.put(item.id(), item);
    }

    public void addFishingLocation(FishingLocationInfo info) {
        fishingLocations.put(info.name(), info);
    }

    public void addLocation(SkyBlockLocation loc) {
        locations.put(loc.id(), loc);
    }

    public Optional<SkyBlockItem> item(String id) { return Optional.ofNullable(items.get(id)); }
    public Map<String, SkyBlockItem> allItems() { return Collections.unmodifiableMap(items); }
    public Map<String, SkyBlockItem> miningResources() { return Collections.unmodifiableMap(miningResources); }
    public Map<String, SkyBlockItem> farmingCrops() { return Collections.unmodifiableMap(farmingCrops); }
    public Map<String, FishingLocationInfo> fishingLocations() { return Collections.unmodifiableMap(fishingLocations); }
    public Map<String, SkyBlockLocation> locations() { return Collections.unmodifiableMap(locations); }
    public Map<String, EquipmentInfo> equipment() { return Collections.unmodifiableMap(equipment); }
    public int totalItems() { return items.size(); }
}
