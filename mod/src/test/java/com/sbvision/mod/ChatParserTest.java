package com.sbvision.mod;

import com.sbvision.mod.ChatParser.EventType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ChatParserTest {

    private ChatParser parser;

    @BeforeEach
    void setUp() {
        parser = new ChatParser();
    }

    // ── Auction House ──

    @Test
    void parseAHSold() {
        var events = parser.parse("[Auction] Diamond Sword sold for 1,500,000 coins!");
        assertEquals(1, events.size());
        assertEquals(EventType.AH_SOLD, events.get(0).type());
        assertEquals("Diamond Sword", events.get(0).data().get("item"));
        assertEquals("1,500,000", events.get(0).data().get("coins"));
    }

    @Test
    void parseAHBought() {
        var events = parser.parse("You purchased Aspect of the End for 250,000 coins!");
        assertEquals(1, events.size());
        assertEquals(EventType.AH_BOUGHT, events.get(0).type());
        assertEquals("Aspect of the End", events.get(0).data().get("item"));
    }

    @Test
    void parseAHClaimed() {
        var events = parser.parse("You collected 500,000 coins from selling Hyperion to Player123");
        assertEquals(1, events.size());
        assertEquals(EventType.AH_CLAIMED, events.get(0).type());
        assertEquals("500,000", events.get(0).data().get("coins"));
        assertEquals("Player123", events.get(0).data().get("buyer"));
    }

    @Test
    void parseAHOutbid() {
        var events = parser.parse("You have been outbid on Wither Chestplate by RichPlayer!");
        assertEquals(1, events.size());
        assertEquals(EventType.AH_OUTBID, events.get(0).type());
        assertEquals("Wither Chestplate", events.get(0).data().get("item"));
    }

    @Test
    void parseAHExpired() {
        var events = parser.parse("Your auction for Zombie Sword has expired");
        assertEquals(1, events.size());
        assertEquals(EventType.AH_EXPIRED, events.get(0).type());
    }

    // ── Bazaar ──

    @Test
    void parseBZInstantBuy() {
        var events = parser.parse("[Bazaar] Bought 64x Enchanted Diamond for 1,280,000 coins!");
        assertEquals(1, events.size());
        assertEquals(EventType.BZ_INSTANT_BUY, events.get(0).type());
        assertEquals("64", events.get(0).data().get("quantity"));
        assertEquals("Enchanted Diamond", events.get(0).data().get("item"));
    }

    @Test
    void parseBZInstantSell() {
        var events = parser.parse("[Bazaar] Sold 128x Wheat for 768 coins!");
        assertEquals(1, events.size());
        assertEquals(EventType.BZ_INSTANT_SELL, events.get(0).type());
        assertEquals("128", events.get(0).data().get("quantity"));
    }

    @Test
    void parseBZOrderFilled() {
        var events = parser.parse("[Bazaar] Your Buy order for Enchanted Iron was filled!");
        assertEquals(1, events.size());
        assertEquals(EventType.BZ_ORDER_FILLED, events.get(0).type());
        assertEquals("Buy", events.get(0).data().get("type"));
        assertEquals("Enchanted Iron", events.get(0).data().get("item"));
    }

    // ── Dungeons ──

    @Test
    void parseDungeonComplete() {
        var events = parser.parse("DUNGEON COMPLETE!");
        assertEquals(1, events.size());
        assertEquals(EventType.DUNGEON_COMPLETE, events.get(0).type());
    }

    @Test
    void parseDungeonScore() {
        var events = parser.parse("Team Score: 300 (S+)");
        assertEquals(1, events.size());
        assertEquals(EventType.DUNGEON_SCORE, events.get(0).type());
        assertEquals("300", events.get(0).data().get("score"));
        assertEquals("S+", events.get(0).data().get("grade"));
    }

    @Test
    void parseDungeonDeath() {
        var events = parser.parse("Player1 was killed by Livid");
        assertEquals(1, events.size());
        assertEquals(EventType.DUNGEON_DEATH, events.get(0).type());
        assertEquals("Player1", events.get(0).data().get("player"));
        assertEquals("Livid", events.get(0).data().get("killer"));
    }

    // ── Slayer ──

    @Test
    void parseSlayerComplete() {
        var events = parser.parse("SLAYER QUEST COMPLETE!");
        assertEquals(1, events.size());
        assertEquals(EventType.SLAYER_COMPLETE, events.get(0).type());
    }

    @Test
    void parseSlayerXP() {
        var events = parser.parse("+25 Zombie Slayer XP");
        assertEquals(1, events.size());
        assertEquals(EventType.SLAYER_XP, events.get(0).type());
        assertEquals("25", events.get(0).data().get("xp"));
        assertEquals("Zombie", events.get(0).data().get("type"));
    }

    // ── Skills ──

    @Test
    void parseSkillXP() {
        var events = parser.parse("+12.5 Mining (5,000/10,000)");
        assertEquals(1, events.size());
        assertEquals(EventType.SKILL_XP, events.get(0).type());
        assertEquals("12.5", events.get(0).data().get("xp"));
        assertEquals("Mining", events.get(0).data().get("skill"));
    }

    @Test
    void parseSkillLevelUp() {
        var events = parser.parse("SKILL LEVEL UP Mining 25");
        assertEquals(1, events.size());
        assertEquals(EventType.SKILL_LEVEL_UP, events.get(0).type());
        assertEquals("Mining", events.get(0).data().get("skill"));
        assertEquals("25", events.get(0).data().get("level"));
    }

    @Test
    void parseCollectionUnlock() {
        var events = parser.parse("COLLECTION Diamond VIII");
        assertEquals(1, events.size());
        assertEquals(EventType.COLLECTION_UNLOCK, events.get(0).type());
        assertEquals("Diamond", events.get(0).data().get("collection"));
        assertEquals("VIII", events.get(0).data().get("tier"));
    }

    // ── Economy ──

    @Test
    void parseCoinsGain() {
        var events = parser.parse("+5,000 coins");
        assertEquals(1, events.size());
        assertEquals(EventType.COINS_GAIN, events.get(0).type());
    }

    @Test
    void parseCoinsLoss() {
        var events = parser.parse("-10,000 coins");
        assertEquals(1, events.size());
        assertEquals(EventType.COINS_LOSS, events.get(0).type());
    }

    // ── General ──

    @Test
    void parseRareDrop() {
        var events = parser.parse("RARE DROP! Wither Catalyst (Pray RNGesus)");
        assertEquals(1, events.size());
        assertEquals(EventType.RARE_DROP, events.get(0).type());
        assertEquals("Wither Catalyst", events.get(0).data().get("item"));
        assertEquals("Pray RNGesus", events.get(0).data().get("rarity"));
    }

    @Test
    void parsePetDrop() {
        var events = parser.parse("PET DROP! Legendary Tiger");
        assertEquals(1, events.size());
        assertEquals(EventType.PET_DROP, events.get(0).type());
        assertEquals("Legendary Tiger", events.get(0).data().get("pet"));
    }

    @Test
    void parseCommissionComplete() {
        var events = parser.parse("Commission Complete!");
        assertEquals(1, events.size());
        assertEquals(EventType.COMMISSION_COMPLETE, events.get(0).type());
    }

    @Test
    void parseServerRestart() {
        var events = parser.parse("Server closing: Restarting");
        assertEquals(1, events.size());
        assertEquals(EventType.SERVER_RESTART, events.get(0).type());
    }

    @Test
    void parseLobbyJoin() {
        var events = parser.parse("Sending to server mini423C...");
        assertEquals(1, events.size());
        assertEquals(EventType.LOBBY_JOIN, events.get(0).type());
        assertEquals("mini423C", events.get(0).data().get("server"));
    }

    // ── Integration ──

    @Test
    void stripsColorCodes() {
        var events = parser.parse("§6+5,000 coins");
        assertEquals(1, events.size());
        assertEquals(EventType.COINS_GAIN, events.get(0).type());
    }

    @Test
    void blankMessageReturnsEmpty() {
        assertTrue(parser.parse("").isEmpty());
        assertTrue(parser.parse("   ").isEmpty());
    }

    @Test
    void sessionStatsTracked() {
        parser.parse("[Bazaar] Sold 64x Wheat for 384 coins!");
        parser.parse("[Bazaar] Bought 32x Diamond for 5,000 coins!");
        parser.parse("RARE DROP! Something (Wow)");
        parser.parse("SLAYER QUEST COMPLETE!");
        parser.parse("Commission Complete!");
        parser.parse("DUNGEON COMPLETE!");

        var stats = parser.getSessionStats();
        assertEquals(384.0, stats.get("totalCoinsGained"));
        assertEquals(5000.0, stats.get("totalCoinsSpent"));
        assertEquals(1, stats.get("rareDrops"));
        assertEquals(1, stats.get("slayersCompleted"));
        assertEquals(1, stats.get("commissionsCompleted"));
        assertEquals(1, stats.get("dungeonsCompleted"));
        assertEquals(2, stats.get("bzTransactions"));
    }

    @Test
    void listenerNotified() {
        AtomicInteger count = new AtomicInteger();
        parser.addListener(e -> count.incrementAndGet());
        parser.parse("DUNGEON COMPLETE!");
        assertEquals(1, count.get());
    }

    @Test
    void recentEventsStored() {
        parser.parse("SLAYER QUEST COMPLETE!");
        parser.parse("Commission Complete!");
        assertEquals(2, parser.getRecentEvents().size());
        assertEquals(1, parser.getEventsOfType(EventType.SLAYER_COMPLETE).size());
    }
}
