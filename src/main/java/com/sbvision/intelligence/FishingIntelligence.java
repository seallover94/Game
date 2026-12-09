package com.sbvision.intelligence;

import com.sbvision.knowledge.FishingLocationInfo;
import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.market.MarketIntelligence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * High-level fishing strategy intelligence for SkyBlock.
 * Tracks catches, understands rod/bait mechanics, and recommends
 * the best fishing location based on progression and market value.
 */
public final class FishingIntelligence {
    private static final Logger LOG = LoggerFactory.getLogger(FishingIntelligence.class);

    /** Rod tiers and their base fishing speed modifier. */
    public enum RodType {
        STARTER_ROD("Starter Rod", 1.0),
        PRISMARINE_ROD("Prismarine Rod", 1.15),
        SPONGE_ROD("Sponge Rod", 1.3),
        CHALLENGING_ROD("Challenging Rod", 1.5),
        ROD_OF_LEGENDS("Rod of Legends", 1.75),
        ROD_OF_THE_SEA("Rod of the Sea", 2.0);

        private final String displayName;
        private final double speedMultiplier;

        RodType(String displayName, double speedMultiplier) {
            this.displayName = displayName;
            this.speedMultiplier = speedMultiplier;
        }

        public String displayName() { return displayName; }
        public double speedMultiplier() { return speedMultiplier; }
    }

    /** Bait types and their effects. */
    public enum BaitType {
        NONE("None", 1.0, 1.0),
        FISH_BAIT("Fish Bait", 1.3, 1.0),
        LIGHT_BAIT("Light Bait", 1.1, 1.0),
        DARK_BAIT("Dark Bait", 1.1, 1.0),
        SPIKED_BAIT("Spiked Bait", 1.0, 1.5),
        WHALE_BAIT("Whale Bait", 1.2, 1.2),
        BLESSED_BAIT("Blessed Bait", 1.15, 1.3);

        private final String displayName;
        private final double speedBonus;
        private final double rareCatchBonus;

        BaitType(String displayName, double speedBonus, double rareCatchBonus) {
            this.displayName = displayName;
            this.speedBonus = speedBonus;
            this.rareCatchBonus = rareCatchBonus;
        }

        public String displayName() { return displayName; }
        public double speedBonus() { return speedBonus; }
        public double rareCatchBonus() { return rareCatchBonus; }
    }

    private final KnowledgeBase knowledge;
    private final MarketIntelligence market;
    private final Instant sessionStart;

    // Thread-safe catch tracking
    private final ConcurrentHashMap<String, LongAdder> catches = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, LongAdder> rareCatches = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, LongAdder> trophyFish = new ConcurrentHashMap<>();
    private final LongAdder totalFishingXp = new LongAdder();
    private final AtomicLong totalCoinsEarned = new AtomicLong();
    private final LongAdder totalCasts = new LongAdder();

    public FishingIntelligence(KnowledgeBase knowledge, MarketIntelligence market) {
        this.knowledge = Objects.requireNonNull(knowledge, "knowledge");
        this.market = Objects.requireNonNull(market, "market");
        this.sessionStart = Instant.now();
    }

    /**
     * Record a fishing catch.
     *
     * @param itemId the catch id (e.g. a fish name or creature id)
     * @param amount the number caught
     */
    public void recordCollection(String itemId, int amount) {
        if (amount <= 0) return;
        catches.computeIfAbsent(itemId, k -> new LongAdder()).add(amount);
        totalCasts.add(amount);

        knowledge.item(itemId).ifPresent(item -> {
            double xp = item.xpPerUnit() * amount;
            totalFishingXp.add((long) xp);
        });

        market.sellPrice(itemId).ifPresent(price -> {
            totalCoinsEarned.addAndGet((long) (price * amount));
        });
    }

    /**
     * Record a rare creature catch (sea creature, etc.).
     */
    public void recordRareCatch(String creatureName, int amount) {
        if (amount <= 0) return;
        rareCatches.computeIfAbsent(creatureName, k -> new LongAdder()).add(amount);
        // Also count in regular catches
        recordCollection(creatureName, amount);
    }

    /**
     * Record a trophy fish catch.
     */
    public void recordTrophyFish(String fishName, int amount) {
        if (amount <= 0) return;
        trophyFish.computeIfAbsent(fishName, k -> new LongAdder()).add(amount);
        recordCollection(fishName, amount);
    }

    /**
     * Calculate the effective fishing speed given rod and bait.
     * Returns a multiplier relative to base fishing speed.
     */
    public double effectiveFishingSpeed(RodType rod, BaitType bait) {
        return rod.speedMultiplier() * bait.speedBonus();
    }

    /**
     * Calculate estimated coins earned per hour based on session data.
     */
    public double coinsPerHour() {
        double hours = elapsedHours();
        return hours > 0 ? totalCoinsEarned.get() / hours : 0.0;
    }

    /**
     * Calculate fishing XP earned per hour based on session data.
     */
    public double xpPerHour() {
        double hours = elapsedHours();
        return hours > 0 ? totalFishingXp.sum() / hours : 0.0;
    }

    /**
     * Recommend the best fishing location based on knowledge base info and market data.
     */
    public String recommend() {
        Map<String, FishingLocationInfo> locations = knowledge.fishingLocations();
        if (locations.isEmpty()) {
            return "No fishing locations in knowledge base.";
        }

        String bestName = null;
        double bestCoinsHr = 0;

        for (Map.Entry<String, FishingLocationInfo> entry : locations.entrySet()) {
            FishingLocationInfo loc = entry.getValue();
            double coinsHr = loc.estimatedCoinsPerHour();

            if (coinsHr > bestCoinsHr) {
                bestCoinsHr = coinsHr;
                bestName = loc.name();
            }
        }

        if (bestName == null) {
            return "No suitable fishing location found.";
        }

        FishingLocationInfo best = locations.get(bestName);
        String creatures = String.join(", ", best.creatures());
        return String.format("Fish at %s (~%.0f coins/hr, ~%.0f xp/hr). Creatures: %s. Requires: %s",
                bestName, best.estimatedCoinsPerHour(), best.estimatedXpPerHour(),
                creatures, best.requirement());
    }

    /**
     * Return current session statistics.
     */
    public Map<String, Object> getStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("sessionDurationMinutes", Duration.between(sessionStart, Instant.now()).toMinutes());
        stats.put("totalCoinsEarned", totalCoinsEarned.get());
        stats.put("totalFishingXp", totalFishingXp.sum());
        stats.put("coinsPerHour", coinsPerHour());
        stats.put("xpPerHour", xpPerHour());
        stats.put("totalCasts", totalCasts.sum());

        Map<String, Long> catchMap = new LinkedHashMap<>();
        catches.forEach((id, adder) -> catchMap.put(id, adder.sum()));
        stats.put("catches", catchMap);

        Map<String, Long> rareMap = new LinkedHashMap<>();
        rareCatches.forEach((id, adder) -> rareMap.put(id, adder.sum()));
        stats.put("rareCatches", rareMap);

        Map<String, Long> trophyMap = new LinkedHashMap<>();
        trophyFish.forEach((id, adder) -> trophyMap.put(id, adder.sum()));
        stats.put("trophyFish", trophyMap);

        return stats;
    }

    /** Total items caught for a given type. */
    public long totalCaught(String itemId) {
        LongAdder adder = catches.get(itemId);
        return adder != null ? adder.sum() : 0;
    }

    private double elapsedHours() {
        return Duration.between(sessionStart, Instant.now()).toMillis() / 3_600_000.0;
    }
}
