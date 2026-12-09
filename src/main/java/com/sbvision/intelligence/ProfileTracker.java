package com.sbvision.intelligence;

import com.sbvision.database.Database;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks player profile progression: skill levels, collection milestones,
 * slayer XP, dungeon stats, and daily/weekly goals.
 */
public class ProfileTracker {
    private static final Logger LOG = LoggerFactory.getLogger(ProfileTracker.class);

    private final Map<String, Double> skillXp = new ConcurrentHashMap<>();
    private final Map<String, Long> collections = new ConcurrentHashMap<>();
    private final Map<String, Integer> slayerXp = new ConcurrentHashMap<>();
    private final List<Goal> goals = new ArrayList<>();
    private final Instant sessionStart = Instant.now();
    private double totalCoinsEarned;
    private double totalCoinsSpent;

    public record SkillInfo(String name, int level, double xp, double xpToNext, double progressPercent) {}
    public record CollectionMilestone(String item, long collected, long nextTier, int currentTier) {}

    public record Goal(
            String id,
            String description,
            GoalType type,
            String targetSkill,
            double targetValue,
            double currentValue,
            Instant createdAt
    ) {
        public boolean isComplete() { return currentValue >= targetValue; }
        public double progressPercent() { return targetValue > 0 ? Math.min(100, currentValue / targetValue * 100) : 0; }
    }

    public enum GoalType { SKILL_LEVEL, COLLECTION, COINS, SLAYER_XP, CUSTOM }

    public void updateSkillXp(String skill, double xp) {
        skillXp.merge(skill, xp, Double::sum);
        checkGoals(skill, skillXp.get(skill));
    }

    public void updateCollection(String item, long amount) {
        collections.merge(item, amount, Long::sum);
    }

    public void updateSlayerXp(String slayer, int xp) {
        slayerXp.merge(slayer, xp, Integer::sum);
    }

    public void addCoinsEarned(double coins) { totalCoinsEarned += coins; }
    public void addCoinsSpent(double coins) { totalCoinsSpent += coins; }

    public SkillInfo getSkillInfo(String skill) {
        double xp = skillXp.getOrDefault(skill, 0.0);
        int level = xpToLevel(xp);
        double xpForCurrent = levelToXp(level);
        double xpForNext = levelToXp(level + 1);
        double progress = xpForNext > xpForCurrent ? (xp - xpForCurrent) / (xpForNext - xpForCurrent) * 100 : 100;
        return new SkillInfo(skill, level, xp, xpForNext - xp, progress);
    }

    public List<SkillInfo> allSkills() {
        List<SkillInfo> infos = new ArrayList<>();
        for (String skill : SKILLS) {
            infos.add(getSkillInfo(skill));
        }
        return infos;
    }

    public CollectionMilestone getCollectionMilestone(String item) {
        long collected = collections.getOrDefault(item, 0L);
        int tier = collectionTier(collected);
        long nextTier = collectionTierThreshold(tier + 1);
        return new CollectionMilestone(item, collected, nextTier, tier);
    }

    public void addGoal(String description, GoalType type, String target, double targetValue) {
        String id = "goal_" + goals.size();
        goals.add(new Goal(id, description, type, target, targetValue, 0, Instant.now()));
        LOG.info("Goal added: {}", description);
    }

    public List<Goal> activeGoals() {
        return goals.stream().filter(g -> !g.isComplete()).toList();
    }

    public List<Goal> completedGoals() {
        return goals.stream().filter(Goal::isComplete).toList();
    }

    public Map<String, Object> getSessionStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        Duration session = Duration.between(sessionStart, Instant.now());
        stats.put("sessionMinutes", session.toMinutes());
        stats.put("totalCoinsEarned", totalCoinsEarned);
        stats.put("totalCoinsSpent", totalCoinsSpent);
        stats.put("netProfit", totalCoinsEarned - totalCoinsSpent);
        if (session.toMinutes() > 0) {
            stats.put("coinsPerHour", totalCoinsEarned / session.toMinutes() * 60);
        }
        stats.put("skillsTracked", skillXp.size());
        stats.put("collectionsTracked", collections.size());
        stats.put("goalsActive", activeGoals().size());
        stats.put("goalsCompleted", completedGoals().size());
        return stats;
    }

    private void checkGoals(String skill, double currentValue) {
        for (int i = 0; i < goals.size(); i++) {
            Goal g = goals.get(i);
            if (g.type() == GoalType.SKILL_LEVEL && g.targetSkill().equals(skill)) {
                goals.set(i, new Goal(g.id(), g.description(), g.type(), g.targetSkill(),
                        g.targetValue(), currentValue, g.createdAt()));
                if (goals.get(i).isComplete()) {
                    LOG.info("Goal completed: {}", g.description());
                }
            }
        }
    }

    private static int xpToLevel(double xp) {
        for (int i = SKILL_XP_TABLE.length - 1; i >= 0; i--) {
            if (xp >= SKILL_XP_TABLE[i]) return i + 1;
        }
        return 0;
    }

    private static double levelToXp(int level) {
        if (level <= 0) return 0;
        if (level > SKILL_XP_TABLE.length) return SKILL_XP_TABLE[SKILL_XP_TABLE.length - 1] * 2;
        return SKILL_XP_TABLE[level - 1];
    }

    private static int collectionTier(long collected) {
        int tier = 0;
        for (long threshold : COLLECTION_TIERS) {
            if (collected >= threshold) tier++;
            else break;
        }
        return tier;
    }

    private static long collectionTierThreshold(int tier) {
        if (tier <= 0) return 0;
        if (tier > COLLECTION_TIERS.length) return COLLECTION_TIERS[COLLECTION_TIERS.length - 1] * 2;
        return COLLECTION_TIERS[tier - 1];
    }

    private static final double[] SKILL_XP_TABLE = {
            50, 175, 375, 675, 1175, 1925, 2925, 4425, 6425, 9925,
            14925, 22425, 32425, 47425, 67425, 97425, 147425, 222425, 322425, 522425,
            822425, 1222425, 1722425, 2322425, 3022425, 3822425, 4722425, 5722425, 6822425, 8022425,
            9322425, 10722425, 12222425, 13822425, 15522425, 17322425, 19222425, 21222425, 23322425, 25522425,
            27822425, 30222425, 32722425, 35322425, 38072425, 40972425, 44072425, 47472425, 51172425, 55172425
    };

    private static final long[] COLLECTION_TIERS = {
            50, 100, 250, 1000, 2500, 5000, 10000, 25000, 50000, 100000
    };

    private static final List<String> SKILLS = List.of(
            "mining", "farming", "combat", "foraging", "fishing",
            "enchanting", "alchemy", "taming", "carpentry", "runecrafting",
            "social", "dungeoneering"
    );

    public List<String> allSkillNames() { return SKILLS; }
}
