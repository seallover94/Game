package com.sbvision.intelligence;

import com.sbvision.market.MarketIntelligence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Calculates optimal minion setups for maximum coins/day based on
 * current bazaar prices, minion tiers, fuel, and upgrades.
 */
public class MinionOptimizer {
    private static final Logger LOG = LoggerFactory.getLogger(MinionOptimizer.class);

    private final MarketIntelligence market;
    private final List<MinionType> minionTypes;

    public MinionOptimizer(MarketIntelligence market) {
        this.market = Objects.requireNonNull(market);
        this.minionTypes = loadMinionTypes();
    }

    public record MinionType(
            String id,
            String name,
            String category,
            String producesItem,
            double baseActionsPerHour,
            int maxTier
    ) {}

    public record MinionSetup(
            String minionId,
            String minionName,
            int tier,
            String fuel,
            double speedMultiplier,
            double itemsPerDay,
            double coinsPerDay,
            String producesItem
    ) implements Comparable<MinionSetup> {
        @Override
        public int compareTo(MinionSetup o) {
            return Double.compare(o.coinsPerDay, this.coinsPerDay);
        }
    }

    public List<MinionSetup> optimizeAll(int tier) {
        List<MinionSetup> setups = new ArrayList<>();
        for (MinionType type : minionTypes) {
            int useTier = Math.min(tier, type.maxTier());
            for (Fuel fuel : Fuel.values()) {
                MinionSetup setup = calculateSetup(type, useTier, fuel);
                setups.add(setup);
            }
        }
        Collections.sort(setups);
        return setups;
    }

    public List<MinionSetup> topMinions(int tier, int limit) {
        List<MinionSetup> all = optimizeAll(tier);
        // Deduplicate by minion (keep best fuel per minion)
        Map<String, MinionSetup> best = new LinkedHashMap<>();
        for (MinionSetup s : all) {
            best.merge(s.minionId(), s, (a, b) -> a.coinsPerDay() >= b.coinsPerDay() ? a : b);
        }
        List<MinionSetup> deduped = new ArrayList<>(best.values());
        deduped.sort(MinionSetup::compareTo);
        return deduped.subList(0, Math.min(limit, deduped.size()));
    }

    private MinionSetup calculateSetup(MinionType type, int tier, Fuel fuel) {
        double speedMult = tierSpeedMultiplier(tier) * fuel.speedMultiplier;
        double actionsPerHour = type.baseActionsPerHour() * speedMult;
        double itemsPerDay = actionsPerHour * 24;

        double sellPrice = market.sellPrice(type.producesItem())
                .or(() -> market.buyPrice(type.producesItem()))
                .orElse(0.0);
        double coinsPerDay = itemsPerDay * sellPrice;

        // Subtract fuel cost per day
        if (fuel.costPerDay > 0) {
            coinsPerDay -= fuel.costPerDay;
        }

        return new MinionSetup(
                type.id(), type.name(), tier,
                fuel.name(), fuel.speedMultiplier,
                itemsPerDay, Math.max(0, coinsPerDay),
                type.producesItem()
        );
    }

    private double tierSpeedMultiplier(int tier) {
        return switch (tier) {
            case 1 -> 1.0;
            case 2 -> 1.05;
            case 3 -> 1.1;
            case 4 -> 1.15;
            case 5 -> 1.22;
            case 6 -> 1.3;
            case 7 -> 1.38;
            case 8 -> 1.47;
            case 9 -> 1.58;
            case 10 -> 1.7;
            case 11 -> 1.85;
            case 12 -> 2.0;
            default -> 1.0;
        };
    }

    public enum Fuel {
        NONE(1.0, 0),
        COAL(1.05, 500),
        BLOCK_OF_COAL(1.1, 2000),
        ENCHANTED_CHARCOAL(1.2, 5000),
        ENCHANTED_COAL(1.3, 15000),
        ENCHANTED_LAVA_BUCKET(1.25, 25000),
        PLASMA_BUCKET(1.35, 100000),
        HAMSTER_WHEEL(1.5, 50000);

        final double speedMultiplier;
        final double costPerDay;

        Fuel(double speedMultiplier, double costPerDay) {
            this.speedMultiplier = speedMultiplier;
            this.costPerDay = costPerDay;
        }
    }

    private static List<MinionType> loadMinionTypes() {
        return List.of(
                new MinionType("cobblestone", "Cobblestone Minion", "mining", "cobblestone", 14.4, 12),
                new MinionType("diamond", "Diamond Minion", "mining", "diamond", 12.0, 12),
                new MinionType("gold", "Gold Minion", "mining", "gold_ingot", 12.6, 12),
                new MinionType("iron", "Iron Minion", "mining", "iron_ingot", 13.2, 12),
                new MinionType("lapis", "Lapis Minion", "mining", "lapis_lazuli", 14.4, 12),
                new MinionType("redstone", "Redstone Minion", "mining", "redstone", 14.4, 12),
                new MinionType("emerald", "Emerald Minion", "mining", "emerald", 12.0, 12),
                new MinionType("obsidian", "Obsidian Minion", "mining", "obsidian", 10.8, 12),
                new MinionType("glowstone", "Glowstone Minion", "mining", "glowstone_dust", 13.2, 12),
                new MinionType("gravel", "Gravel Minion", "mining", "gravel", 14.4, 12),
                new MinionType("clay", "Clay Minion", "fishing", "clay_ball", 13.2, 12),
                new MinionType("fishing", "Fishing Minion", "fishing", "raw_fish", 15.0, 12),
                new MinionType("wheat", "Wheat Minion", "farming", "wheat", 15.0, 12),
                new MinionType("carrot", "Carrot Minion", "farming", "carrot", 14.4, 12),
                new MinionType("potato", "Potato Minion", "farming", "potato", 14.4, 12),
                new MinionType("pumpkin", "Pumpkin Minion", "farming", "pumpkin", 12.0, 12),
                new MinionType("melon", "Melon Minion", "farming", "melon", 12.0, 12),
                new MinionType("sugar_cane", "Sugar Cane Minion", "farming", "sugar_cane", 13.2, 12),
                new MinionType("cactus", "Cactus Minion", "farming", "cactus", 13.2, 12),
                new MinionType("cocoa", "Cocoa Minion", "farming", "cocoa_beans", 13.2, 12),
                new MinionType("nether_wart", "Nether Wart Minion", "farming", "nether_wart", 12.0, 12),
                new MinionType("zombie", "Zombie Minion", "combat", "rotten_flesh", 14.4, 12),
                new MinionType("skeleton", "Skeleton Minion", "combat", "bone", 14.4, 12),
                new MinionType("spider", "Spider Minion", "combat", "string", 14.4, 12),
                new MinionType("slime", "Slime Minion", "combat", "slime_ball", 15.0, 12),
                new MinionType("blaze", "Blaze Minion", "combat", "blaze_rod", 12.0, 12),
                new MinionType("magma_cube", "Magma Cube Minion", "combat", "magma_cream", 13.2, 12),
                new MinionType("enderman", "Enderman Minion", "combat", "ender_pearl", 12.0, 12)
        );
    }

    public List<MinionType> allMinionTypes() { return Collections.unmodifiableList(minionTypes); }
}
