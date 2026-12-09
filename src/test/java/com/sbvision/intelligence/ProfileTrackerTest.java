package com.sbvision.intelligence;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class ProfileTrackerTest {

    private ProfileTracker tracker;

    @BeforeEach
    void setUp() {
        tracker = new ProfileTracker();
    }

    @Test
    void skillXpTracking() {
        tracker.updateSkillXp("mining", 500);
        var info = tracker.getSkillInfo("mining");
        assertEquals("mining", info.name());
        assertTrue(info.level() >= 1);
        assertEquals(500, info.xp(), 0.01);
    }

    @Test
    void skillLevelCalculation() {
        tracker.updateSkillXp("farming", 50);
        assertEquals(1, tracker.getSkillInfo("farming").level());

        tracker.updateSkillXp("farming", 125);
        assertEquals(2, tracker.getSkillInfo("farming").level());
    }

    @Test
    void collectionMilestones() {
        tracker.updateCollection("diamond", 100);
        var milestone = tracker.getCollectionMilestone("diamond");
        assertEquals(100, milestone.collected());
        assertTrue(milestone.currentTier() >= 1);
    }

    @Test
    void allSkillsReturnsAll() {
        var skills = tracker.allSkills();
        assertTrue(skills.size() >= 10);
    }

    @Test
    void goalTracking() {
        tracker.addGoal("Reach Mining 10", ProfileTracker.GoalType.SKILL_LEVEL, "mining", 10000);
        assertEquals(1, tracker.activeGoals().size());
        assertEquals(0, tracker.completedGoals().size());
    }

    @Test
    void goalCompletion() {
        tracker.addGoal("Get mining XP", ProfileTracker.GoalType.SKILL_LEVEL, "mining", 100);
        tracker.updateSkillXp("mining", 150);
        assertEquals(0, tracker.activeGoals().size());
        assertEquals(1, tracker.completedGoals().size());
    }

    @Test
    void sessionStats() {
        tracker.addCoinsEarned(50000);
        tracker.addCoinsSpent(10000);
        var stats = tracker.getSessionStats();
        assertEquals(50000.0, stats.get("totalCoinsEarned"));
        assertEquals(10000.0, stats.get("totalCoinsSpent"));
        assertEquals(40000.0, stats.get("netProfit"));
    }

    @Test
    void slayerXpTracking() {
        tracker.updateSlayerXp("revenant", 100);
        tracker.updateSlayerXp("revenant", 200);
        // No crash, internal state updated
        assertNotNull(tracker.getSessionStats());
    }

    @Test
    void goalProgress() {
        tracker.addGoal("Mining goal", ProfileTracker.GoalType.SKILL_LEVEL, "mining", 1000);
        tracker.updateSkillXp("mining", 500);
        var active = tracker.activeGoals();
        assertEquals(1, active.size());
        assertEquals(50.0, active.getFirst().progressPercent(), 0.01);
    }
}
