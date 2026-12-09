package com.sbvision.intelligence;

import com.sbvision.market.MarketIntelligence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.LongAdder;

/**
 * Tracks slayer boss performance: kill times, profit per boss, XP rates,
 * and rare drop tracking. Recommends the most profitable slayer tier.
 */
public class SlayerIntelligence {
    private static final Logger LOG = LoggerFactory.getLogger(SlayerIntelligence.class);

    private final MarketIntelligence market;
    private final Map<String, List<SlayerKill>> killHistory = new LinkedHashMap<>();
    private final Map<String, LongAdder> totalXp = new LinkedHashMap<>();
    private final Map<String, List<String>> rareDrops = new LinkedHashMap<>();
    private final Instant sessionStart = Instant.now();

    public SlayerIntelligence(MarketIntelligence market) {
        this.market = Objects.requireNonNull(market);
    }

    public record SlayerBoss(
            String id,
            String name,
            int tier,
            int xpReward,
            double spawnCost,
            double avgDropValue,
            List<RareDrop> possibleDrops
    ) {}

    public record RareDrop(String name, String itemId, double dropChance, double estimatedValue) {}

    public record SlayerKill(
            String bossId,
            int tier,
            Duration killTime,
            double coinsSpent,
            double coinsEarned,
            int xpGained,
            List<String> drops,
            Instant timestamp
    ) {}

    public record SlayerRecommendation(
            String bossId,
            String bossName,
            int tier,
            double avgProfitPerKill,
            double avgKillTimeSeconds,
            double profitPerHour,
            double xpPerHour,
            int totalKills,
            String reasoning
    ) implements Comparable<SlayerRecommendation> {
        @Override
        public int compareTo(SlayerRecommendation o) {
            return Double.compare(o.profitPerHour, this.profitPerHour);
        }
    }

    public void recordKill(String bossId, int tier, Duration killTime,
                           double coinsSpent, double coinsEarned, int xpGained, List<String> drops) {
        SlayerKill kill = new SlayerKill(bossId, tier, killTime, coinsSpent, coinsEarned, xpGained, drops, Instant.now());
        killHistory.computeIfAbsent(bossId + "_t" + tier, k -> new ArrayList<>()).add(kill);
        totalXp.computeIfAbsent(bossId, k -> new LongAdder()).add(xpGained);
        if (drops != null) {
            for (String drop : drops) {
                rareDrops.computeIfAbsent(bossId, k -> new ArrayList<>()).add(drop);
            }
        }
        LOG.info("Slayer kill: {} T{} in {}s, profit: {}", bossId, tier, killTime.toSeconds(),
                coinsEarned - coinsSpent);
    }

    public List<SlayerRecommendation> recommend() {
        List<SlayerRecommendation> recs = new ArrayList<>();
        for (SlayerBoss boss : BOSSES) {
            String key = boss.id() + "_t" + boss.tier();
            List<SlayerKill> kills = killHistory.getOrDefault(key, List.of());

            double avgProfit;
            double avgKillTime;
            String reasoning;

            if (kills.size() >= 3) {
                avgProfit = kills.stream().mapToDouble(k -> k.coinsEarned() - k.coinsSpent()).average().orElse(0);
                avgKillTime = kills.stream().mapToDouble(k -> k.killTime().toSeconds()).average().orElse(120);
                reasoning = String.format("Based on %d kills, avg profit %.0f/kill", kills.size(), avgProfit);
            } else {
                avgProfit = boss.avgDropValue() - boss.spawnCost();
                avgKillTime = estimateKillTime(boss.tier());
                reasoning = "Estimated from base values (need " + (3 - kills.size()) + " more kills for real data)";
            }

            double profitPerHour = avgKillTime > 0 ? (avgProfit / avgKillTime) * 3600 : 0;
            double xpPerHour = avgKillTime > 0 ? (boss.xpReward() / avgKillTime) * 3600 : 0;

            recs.add(new SlayerRecommendation(
                    boss.id(), boss.name(), boss.tier(),
                    avgProfit, avgKillTime, profitPerHour, xpPerHour,
                    kills.size(), reasoning
            ));
        }
        Collections.sort(recs);
        return recs;
    }

    public Optional<SlayerRecommendation> bestSlayer() {
        List<SlayerRecommendation> recs = recommend();
        return recs.isEmpty() ? Optional.empty() : Optional.of(recs.getFirst());
    }

    public Map<String, Object> getStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("sessionMinutes", Duration.between(sessionStart, Instant.now()).toMinutes());
        int totalKills = killHistory.values().stream().mapToInt(List::size).sum();
        stats.put("totalKills", totalKills);
        stats.put("totalXp", totalXp.values().stream().mapToLong(LongAdder::sum).sum());
        stats.put("rareDrops", rareDrops.values().stream().mapToInt(List::size).sum());

        Map<String, Integer> killsByBoss = new LinkedHashMap<>();
        killHistory.forEach((key, kills) -> killsByBoss.put(key, kills.size()));
        stats.put("killsByBoss", killsByBoss);
        return stats;
    }

    public int totalKills() {
        return killHistory.values().stream().mapToInt(List::size).sum();
    }

    private double estimateKillTime(int tier) {
        return switch (tier) {
            case 1 -> 30;
            case 2 -> 60;
            case 3 -> 120;
            case 4 -> 180;
            case 5 -> 300;
            default -> 120;
        };
    }

    private static final List<SlayerBoss> BOSSES = List.of(
            new SlayerBoss("revenant", "Revenant Horror", 1, 5, 2000, 2500, List.of()),
            new SlayerBoss("revenant", "Revenant Horror", 2, 25, 7500, 10000,
                    List.of(new RareDrop("Revenant Viscera", "revenant_viscera", 0.1, 5000))),
            new SlayerBoss("revenant", "Revenant Horror", 3, 100, 25000, 35000,
                    List.of(new RareDrop("Revenant Catalyst", "revenant_catalyst", 0.05, 50000))),
            new SlayerBoss("revenant", "Revenant Horror", 4, 500, 50000, 80000,
                    List.of(new RareDrop("Scythe Blade", "scythe_blade", 0.01, 5_000_000),
                            new RareDrop("Snake Rune", "snake_rune", 0.02, 100_000))),
            new SlayerBoss("tarantula", "Tarantula Broodfather", 1, 5, 2000, 2200, List.of()),
            new SlayerBoss("tarantula", "Tarantula Broodfather", 2, 25, 7500, 9000,
                    List.of(new RareDrop("Tarantula Web", "tarantula_web", 0.1, 8000))),
            new SlayerBoss("tarantula", "Tarantula Broodfather", 3, 100, 25000, 30000,
                    List.of(new RareDrop("Fly Swatter", "fly_swatter", 0.03, 200_000))),
            new SlayerBoss("tarantula", "Tarantula Broodfather", 4, 500, 50000, 70000,
                    List.of(new RareDrop("Digested Mosquito", "digested_mosquito", 0.005, 10_000_000))),
            new SlayerBoss("sven", "Sven Packmaster", 1, 5, 2000, 2000, List.of()),
            new SlayerBoss("sven", "Sven Packmaster", 2, 25, 7500, 8500, List.of()),
            new SlayerBoss("sven", "Sven Packmaster", 3, 100, 25000, 28000,
                    List.of(new RareDrop("Red Claw Egg", "red_claw_egg", 0.02, 500_000))),
            new SlayerBoss("sven", "Sven Packmaster", 4, 500, 50000, 65000,
                    List.of(new RareDrop("Overflux Capacitor", "overflux_capacitor", 0.003, 25_000_000))),
            new SlayerBoss("enderman", "Voidgloom Seraph", 1, 5, 2000, 3000, List.of()),
            new SlayerBoss("enderman", "Voidgloom Seraph", 2, 25, 7500, 12000, List.of()),
            new SlayerBoss("enderman", "Voidgloom Seraph", 3, 100, 25000, 40000,
                    List.of(new RareDrop("Judgement Core", "judgement_core", 0.01, 10_000_000))),
            new SlayerBoss("enderman", "Voidgloom Seraph", 4, 500, 50000, 90000,
                    List.of(new RareDrop("Etherwarp Conduit", "etherwarp_conduit", 0.005, 15_000_000)))
    );

    public List<SlayerBoss> allBosses() { return BOSSES; }
}
