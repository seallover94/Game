package com.sbvision.intelligence;

import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.knowledge.SkyBlockItem;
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
 * High-level farming strategy intelligence for SkyBlock.
 * Tracks crop harvests, understands garden progression and farming fortune,
 * and recommends the best crop to farm based on market prices and equipment.
 */
public final class FarmingIntelligence {
    private static final Logger LOG = LoggerFactory.getLogger(FarmingIntelligence.class);

    /** Crop growth stages used in garden farming. */
    public enum GrowthStage {
        SEED(0, "Seed"),
        SPROUTING(1, "Sprouting"),
        GROWING(2, "Growing"),
        MATURE(3, "Mature"),
        HARVESTABLE(4, "Harvestable");

        private final int level;
        private final String displayName;

        GrowthStage(int level, String displayName) {
            this.level = level;
            this.displayName = displayName;
        }

        public int level() { return level; }
        public String displayName() { return displayName; }
    }

    /** Base Farming Fortune values by tool tier. */
    private static final double BASE_FARMING_FORTUNE = 100.0;

    private final KnowledgeBase knowledge;
    private final MarketIntelligence market;
    private final Instant sessionStart;

    // Thread-safe harvest tracking
    private final ConcurrentHashMap<String, LongAdder> harvested = new ConcurrentHashMap<>();
    private final LongAdder totalFarmingXp = new LongAdder();
    private final AtomicLong totalCoinsEarned = new AtomicLong();

    // Garden and contest tracking
    private final ConcurrentHashMap<String, Integer> gardenMilestones = new ConcurrentHashMap<>();
    private final LongAdder contestsParticipated = new LongAdder();
    private final LongAdder contestMedals = new LongAdder();

    // Farming fortune affects drop rate; default 100 (1x)
    private volatile double farmingFortune = BASE_FARMING_FORTUNE;

    public FarmingIntelligence(KnowledgeBase knowledge, MarketIntelligence market) {
        this.knowledge = Objects.requireNonNull(knowledge, "knowledge");
        this.market = Objects.requireNonNull(market, "market");
        this.sessionStart = Instant.now();
    }

    /**
     * Record a crop harvest.
     *
     * @param itemId the crop id (e.g. "wheat", "nether_wart")
     * @param amount the number of crops harvested
     */
    public void recordCollection(String itemId, int amount) {
        if (amount <= 0) return;
        harvested.computeIfAbsent(itemId, k -> new LongAdder()).add(amount);

        knowledge.item(itemId).ifPresent(item -> {
            double xp = item.xpPerUnit() * amount;
            totalFarmingXp.add((long) xp);
        });

        market.sellPrice(itemId).ifPresent(price -> {
            totalCoinsEarned.addAndGet((long) (price * amount));
        });

        // Update garden milestone progress
        gardenMilestones.merge(itemId, amount, Integer::sum);
    }

    /**
     * Record participation in a farming contest.
     *
     * @param earnedMedal true if a medal was earned
     */
    public void recordContestParticipation(boolean earnedMedal) {
        contestsParticipated.increment();
        if (earnedMedal) {
            contestMedals.increment();
        }
    }

    /**
     * Set current farming fortune value.
     * Farming fortune of 100 = base (1x drops), 200 = 2x drops, etc.
     */
    public void setFarmingFortune(double fortune) {
        this.farmingFortune = fortune;
    }

    /** Current farming fortune value. */
    public double farmingFortune() {
        return farmingFortune;
    }

    /**
     * Calculate the effective drop multiplier from farming fortune.
     * Fortune of 100 = 1.0x, 200 = 2.0x, etc.
     */
    public double fortuneMultiplier() {
        return farmingFortune / 100.0;
    }

    /**
     * Calculate estimated coins earned per hour based on session data.
     */
    public double coinsPerHour() {
        double hours = elapsedHours();
        return hours > 0 ? totalCoinsEarned.get() / hours : 0.0;
    }

    /**
     * Calculate farming XP earned per hour based on session data.
     */
    public double xpPerHour() {
        double hours = elapsedHours();
        return hours > 0 ? totalFarmingXp.sum() / hours : 0.0;
    }

    /**
     * Recommend the best crop to farm based on market prices, collection rates,
     * and current farming fortune.
     */
    public String recommend() {
        Map<String, SkyBlockItem> crops = knowledge.farmingCrops();
        if (crops.isEmpty()) {
            return "No farming crops in knowledge base.";
        }

        String bestId = null;
        double bestCoinsPerHour = 0;

        double fortuneMult = fortuneMultiplier();

        for (Map.Entry<String, SkyBlockItem> entry : crops.entrySet()) {
            String id = entry.getKey();
            SkyBlockItem crop = entry.getValue();

            double sellPrice = market.sellPrice(id).orElse(crop.baseValue() * 0.8);
            // averageCollectionRate is per-second; multiply by 3600 for per-hour, then by fortune
            double estimatedCoinsHr = sellPrice * crop.averageCollectionRate() * 3600 * fortuneMult;

            if (estimatedCoinsHr > bestCoinsPerHour) {
                bestCoinsPerHour = estimatedCoinsHr;
                bestId = id;
            }
        }

        if (bestId == null) {
            return "No suitable crop found.";
        }

        SkyBlockItem best = crops.get(bestId);
        return String.format("Farm %s (~%.0f coins/hr at %.0f%% fortune). Requires: %s",
                best.name(), bestCoinsPerHour, farmingFortune, best.requirement());
    }

    /**
     * Return current session statistics.
     */
    public Map<String, Object> getStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("sessionDurationMinutes", Duration.between(sessionStart, Instant.now()).toMinutes());
        stats.put("totalCoinsEarned", totalCoinsEarned.get());
        stats.put("totalFarmingXp", totalFarmingXp.sum());
        stats.put("coinsPerHour", coinsPerHour());
        stats.put("xpPerHour", xpPerHour());
        stats.put("farmingFortune", farmingFortune);
        stats.put("fortuneMultiplier", fortuneMultiplier());
        stats.put("contestsParticipated", contestsParticipated.sum());
        stats.put("contestMedals", contestMedals.sum());

        Map<String, Long> harvestMap = new LinkedHashMap<>();
        harvested.forEach((id, adder) -> harvestMap.put(id, adder.sum()));
        stats.put("cropsHarvested", harvestMap);

        Map<String, Integer> milestones = new LinkedHashMap<>(gardenMilestones);
        stats.put("gardenMilestones", milestones);

        return stats;
    }

    /** Total crops harvested for a given type. */
    public long totalHarvested(String itemId) {
        LongAdder adder = harvested.get(itemId);
        return adder != null ? adder.sum() : 0;
    }

    private double elapsedHours() {
        return Duration.between(sessionStart, Instant.now()).toMillis() / 3_600_000.0;
    }
}
