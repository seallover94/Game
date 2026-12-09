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
 * High-level mining strategy intelligence for SkyBlock.
 * Tracks mining stats, understands locations and commissions, and recommends
 * the best ore/gemstone to mine based on equipment, location, and market prices.
 */
public final class MiningIntelligence {
    private static final Logger LOG = LoggerFactory.getLogger(MiningIntelligence.class);

    /** Known mining locations with their typical resource availability. */
    public enum MiningLocation {
        DWARVEN_MINES("Dwarven Mines", List.of("mithril", "titanium")),
        CRYSTAL_HOLLOWS("Crystal Hollows", List.of("ruby", "jade", "amber", "sapphire", "amethyst", "topaz", "hard_stone")),
        GLACITE_TUNNELS("Glacite Tunnels", List.of("glacite"));

        private final String displayName;
        private final List<String> resources;

        MiningLocation(String displayName, List<String> resources) {
            this.displayName = displayName;
            this.resources = resources;
        }

        public String displayName() { return displayName; }
        public List<String> resources() { return resources; }
    }

    private final KnowledgeBase knowledge;
    private final MarketIntelligence market;
    private final Instant sessionStart;

    // Thread-safe collection tracking
    private final ConcurrentHashMap<String, LongAdder> collected = new ConcurrentHashMap<>();
    private final LongAdder totalMiningXp = new LongAdder();
    private final AtomicLong totalCoinsEarned = new AtomicLong();

    // Commission tracking
    private final ConcurrentHashMap<String, Integer> activeCommissions = new ConcurrentHashMap<>();
    private final LongAdder commissionsCompleted = new LongAdder();

    public MiningIntelligence(KnowledgeBase knowledge, MarketIntelligence market) {
        this.knowledge = Objects.requireNonNull(knowledge, "knowledge");
        this.market = Objects.requireNonNull(market, "market");
        this.sessionStart = Instant.now();
    }

    /**
     * Record a mining collection event.
     *
     * @param itemId the resource id (e.g. "mithril", "ruby")
     * @param amount the number of items collected
     */
    public void recordCollection(String itemId, int amount) {
        if (amount <= 0) return;
        collected.computeIfAbsent(itemId, k -> new LongAdder()).add(amount);

        // Add XP based on knowledge base data
        knowledge.item(itemId).ifPresent(item -> {
            double xp = item.xpPerUnit() * amount;
            totalMiningXp.add((long) xp);
        });

        // Add estimated coin value
        market.sellPrice(itemId).ifPresent(price -> {
            long coins = (long) (price * amount);
            totalCoinsEarned.addAndGet(coins);
        });

        // Update active commissions progress
        activeCommissions.computeIfPresent(itemId, (id, remaining) -> {
            int newRemaining = remaining - amount;
            if (newRemaining <= 0) {
                commissionsCompleted.increment();
                LOG.info("Commission completed for {}", itemId);
                return null; // remove completed commission
            }
            return newRemaining;
        });
    }

    /**
     * Start tracking a commission (e.g. "Mine 500 Mithril").
     */
    public void addCommission(String itemId, int targetAmount) {
        activeCommissions.put(itemId, targetAmount);
    }

    /** Number of commissions completed this session. */
    public long commissionsCompleted() {
        return commissionsCompleted.sum();
    }

    /**
     * Calculate estimated coins earned per hour based on session data.
     */
    public double coinsPerHour() {
        double hours = elapsedHours();
        return hours > 0 ? totalCoinsEarned.get() / hours : 0.0;
    }

    /**
     * Calculate mining XP earned per hour based on session data.
     */
    public double xpPerHour() {
        double hours = elapsedHours();
        return hours > 0 ? totalMiningXp.sum() / hours : 0.0;
    }

    /**
     * Calculate the actual collection rate (items/hour) for a specific resource.
     */
    public double collectionRate(String itemId) {
        LongAdder adder = collected.get(itemId);
        if (adder == null) return 0.0;
        double hours = elapsedHours();
        return hours > 0 ? adder.sum() / hours : 0.0;
    }

    /**
     * Calculate the ratio of actual vs expected collection rate for a resource.
     * A value above 1.0 means outperforming expectations.
     */
    public double collectionEfficiency(String itemId) {
        double actual = collectionRate(itemId);
        return knowledge.item(itemId)
                .map(item -> item.averageCollectionRate() > 0 ? actual / (item.averageCollectionRate() * 3600) : 0.0)
                .orElse(0.0);
    }

    /**
     * Return the best ore/gemstone to mine based on current market prices and
     * expected collection rates in the specified location.
     */
    public String recommend() {
        return recommend(null);
    }

    /**
     * Return the best ore/gemstone to mine, optionally constrained to a location.
     */
    public String recommend(MiningLocation location) {
        Map<String, SkyBlockItem> resources = knowledge.miningResources();
        if (resources.isEmpty()) {
            return "No mining resources in knowledge base.";
        }

        String bestId = null;
        double bestCoinsPerHour = 0;

        for (Map.Entry<String, SkyBlockItem> entry : resources.entrySet()) {
            String id = entry.getKey();
            SkyBlockItem item = entry.getValue();

            // Filter by location if specified
            if (location != null && !location.resources().contains(id)) {
                continue;
            }

            double sellPrice = market.sellPrice(id).orElse(item.baseValue() * 0.8);
            // averageCollectionRate is per-second; multiply by 3600 for per-hour
            double estimatedCoinsHr = sellPrice * item.averageCollectionRate() * 3600;

            if (estimatedCoinsHr > bestCoinsPerHour) {
                bestCoinsPerHour = estimatedCoinsHr;
                bestId = id;
            }
        }

        if (bestId == null) {
            return "No suitable mining resource found" +
                    (location != null ? " in " + location.displayName() : "") + ".";
        }

        SkyBlockItem best = resources.get(bestId);
        String locSuffix = location != null ? " in " + location.displayName() : " at " + best.location();
        return String.format("Mine %s%s (~%.0f coins/hr at current market prices)",
                best.name(), locSuffix, bestCoinsPerHour);
    }

    /**
     * Return current session statistics.
     */
    public Map<String, Object> getStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("sessionDurationMinutes", Duration.between(sessionStart, Instant.now()).toMinutes());
        stats.put("totalCoinsEarned", totalCoinsEarned.get());
        stats.put("totalMiningXp", totalMiningXp.sum());
        stats.put("coinsPerHour", coinsPerHour());
        stats.put("xpPerHour", xpPerHour());
        stats.put("commissionsCompleted", commissionsCompleted.sum());

        Map<String, Long> collections = new LinkedHashMap<>();
        collected.forEach((id, adder) -> collections.put(id, adder.sum()));
        stats.put("resourcesCollected", collections);

        Map<String, Integer> commissions = new LinkedHashMap<>(activeCommissions);
        stats.put("activeCommissions", commissions);

        return stats;
    }

    /** Total items collected for a given resource. */
    public long totalCollected(String itemId) {
        LongAdder adder = collected.get(itemId);
        return adder != null ? adder.sum() : 0;
    }

    private double elapsedHours() {
        return Duration.between(sessionStart, Instant.now()).toMillis() / 3_600_000.0;
    }
}
