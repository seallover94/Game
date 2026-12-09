package com.sbvision.mod;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ChatParser {
    private static final Logger LOG = LoggerFactory.getLogger(ChatParser.class);

    // ── Auction House ──
    private static final Pattern AH_SOLD = Pattern.compile(
            "\\[Auction] (.+?) sold for ([\\d,]+) coins!");
    private static final Pattern AH_BUY = Pattern.compile(
            "You purchased (.+?) for ([\\d,]+) coins!");
    private static final Pattern AH_CLAIM = Pattern.compile(
            "You collected ([\\d,]+) coins? from selling (.+?) to (.+?)");
    private static final Pattern AH_OUTBID = Pattern.compile(
            "You have been outbid on (.+?) by (.+?)!");
    private static final Pattern AH_BIN_BOUGHT = Pattern.compile(
            "\\[Auction] (.+?) bought (.+?) for ([\\d,]+) coins");
    private static final Pattern AH_EXPIRED = Pattern.compile(
            "Your auction for (.+?) has expired");

    // ── Bazaar ──
    private static final Pattern BZ_BUY_ORDER = Pattern.compile(
            "\\[Bazaar] Buy Order (.+?) for ([\\d,]+)x (.+?) at ([\\d,.]+) coins each");
    private static final Pattern BZ_SELL_ORDER = Pattern.compile(
            "\\[Bazaar] Sell Offer (.+?) for ([\\d,]+)x (.+?) at ([\\d,.]+) coins each");
    private static final Pattern BZ_INSTANT_BUY = Pattern.compile(
            "\\[Bazaar] Bought ([\\d,]+)x (.+?) for ([\\d,.]+) coins!");
    private static final Pattern BZ_INSTANT_SELL = Pattern.compile(
            "\\[Bazaar] Sold ([\\d,]+)x (.+?) for ([\\d,.]+) coins!");
    private static final Pattern BZ_ORDER_FILLED = Pattern.compile(
            "\\[Bazaar] Your (.+?) order for (.+?) was filled!");

    // ── Dungeons ──
    private static final Pattern DUNGEON_START = Pattern.compile(
            "Dungeon Starts in (\\d+) seconds?");
    private static final Pattern DUNGEON_COMPLETE = Pattern.compile(
            "DUNGEON COMPLETE!");
    private static final Pattern DUNGEON_LOOT = Pattern.compile(
            "(.+?) has obtained (.+?)!");
    private static final Pattern DUNGEON_SCORE = Pattern.compile(
            "Team Score: (\\d+) \\((.+?)\\)");
    private static final Pattern DUNGEON_DIED = Pattern.compile(
            "(.+?) was killed by (.+?)");
    private static final Pattern DUNGEON_PUZZLE = Pattern.compile(
            "PUZZLE FAIL!");
    private static final Pattern DUNGEON_MILESTONE = Pattern.compile(
            "Milestone (\\d+)");

    // ── Slayer ──
    private static final Pattern SLAYER_START = Pattern.compile(
            "SLAYER QUEST STARTED!");
    private static final Pattern SLAYER_COMPLETE = Pattern.compile(
            "SLAYER QUEST COMPLETE!");
    private static final Pattern SLAYER_FAIL = Pattern.compile(
            "SLAYER QUEST FAILED!");
    private static final Pattern SLAYER_BOSS = Pattern.compile(
            "(.+?) Slayer LVL (\\d+) - (.+?)!");
    private static final Pattern SLAYER_XP = Pattern.compile(
            "\\+([\\d,]+) (.+?) Slayer XP");

    // ── Bestiary ──
    private static final Pattern BESTIARY_LEVEL = Pattern.compile(
            "BESTIARY (.+?) (\\d+)");
    private static final Pattern BESTIARY_KILLS = Pattern.compile(
            "Kill (.+?): ([\\d,]+)/([\\d,]+)");

    // ── Skills & XP ──
    private static final Pattern SKILL_XP = Pattern.compile(
            "\\+([\\d,.]+) (.+?) \\(([\\d,.]+)/([\\d,.]+)\\)");
    private static final Pattern SKILL_LEVEL_UP = Pattern.compile(
            "SKILL LEVEL UP (.+?) (\\d+)");
    private static final Pattern COLLECTION_UNLOCK = Pattern.compile(
            "COLLECTION (.+?) (\\w+)");

    // ── Economy ──
    private static final Pattern COINS_GAIN = Pattern.compile(
            "\\+([\\d,.]+) coins?", Pattern.CASE_INSENSITIVE);
    private static final Pattern COINS_LOSS = Pattern.compile(
            "-([\\d,.]+) coins?", Pattern.CASE_INSENSITIVE);
    private static final Pattern BANK_INTEREST = Pattern.compile(
            "Since your last login, .+ in bank interest");

    // ── General ──
    private static final Pattern RARE_DROP = Pattern.compile(
            "RARE DROP! (.+?) \\((.+?)\\)");
    private static final Pattern PET_DROP = Pattern.compile(
            "PET DROP! (.+?)$");
    private static final Pattern COMMISSION_COMPLETE = Pattern.compile(
            "Commission Complete!");
    private static final Pattern SERVER_RESTART = Pattern.compile(
            "Server closing: Restarting");
    private static final Pattern LOBBY_JOIN = Pattern.compile(
            "Sending to server (.+?)\\.\\.\\.");
    private static final Pattern PROFILE_ID = Pattern.compile(
            "You are playing on profile: (.+?)$");

    public enum EventType {
        AH_SOLD, AH_BOUGHT, AH_CLAIMED, AH_OUTBID, AH_BIN_SOLD, AH_EXPIRED,
        BZ_BUY_ORDER, BZ_SELL_ORDER, BZ_INSTANT_BUY, BZ_INSTANT_SELL, BZ_ORDER_FILLED,
        DUNGEON_START, DUNGEON_COMPLETE, DUNGEON_LOOT, DUNGEON_SCORE, DUNGEON_DEATH, DUNGEON_PUZZLE_FAIL, DUNGEON_MILESTONE,
        SLAYER_START, SLAYER_COMPLETE, SLAYER_FAIL, SLAYER_XP,
        BESTIARY_LEVEL, BESTIARY_KILLS,
        SKILL_XP, SKILL_LEVEL_UP, COLLECTION_UNLOCK,
        COINS_GAIN, COINS_LOSS, BANK_INTEREST,
        RARE_DROP, PET_DROP, COMMISSION_COMPLETE,
        SERVER_RESTART, LOBBY_JOIN, PROFILE_SWITCH
    }

    public record ChatEvent(EventType type, Map<String, String> data, Instant timestamp) {}

    public interface ChatEventListener {
        void onChatEvent(ChatEvent event);
    }

    private final Deque<ChatEvent> recentEvents = new ConcurrentLinkedDeque<>();
    private final List<ChatEventListener> listeners = new CopyOnWriteArrayList<>();
    private static final int MAX_EVENTS = 500;

    // Session counters
    private double totalCoinsGained = 0;
    private double totalCoinsSpent = 0;
    private int ahSales = 0;
    private int ahPurchases = 0;
    private int bzTransactions = 0;
    private int dungeonsCompleted = 0;
    private int slayersCompleted = 0;
    private int rareDrops = 0;
    private int commissionsCompleted = 0;

    public void addListener(ChatEventListener listener) { listeners.add(listener); }
    public void removeListener(ChatEventListener listener) { listeners.remove(listener); }

    public List<ChatEvent> parse(String rawMessage) {
        String text = stripCodes(rawMessage);
        if (text.isBlank()) return List.of();

        List<ChatEvent> events = new ArrayList<>();
        Matcher m;

        // ── Auction House ──
        m = AH_SOLD.matcher(text);
        if (m.find()) {
            events.add(event(EventType.AH_SOLD, "item", m.group(1), "coins", m.group(2)));
            totalCoinsGained += parseNumber(m.group(2));
            ahSales++;
        }

        m = AH_BUY.matcher(text);
        if (m.find()) {
            events.add(event(EventType.AH_BOUGHT, "item", m.group(1), "coins", m.group(2)));
            totalCoinsSpent += parseNumber(m.group(2));
            ahPurchases++;
        }

        m = AH_CLAIM.matcher(text);
        if (m.find()) {
            events.add(event(EventType.AH_CLAIMED, "coins", m.group(1), "item", m.group(2), "buyer", m.group(3)));
            totalCoinsGained += parseNumber(m.group(1));
        }

        m = AH_OUTBID.matcher(text);
        if (m.find()) {
            events.add(event(EventType.AH_OUTBID, "item", m.group(1), "player", m.group(2)));
        }

        m = AH_BIN_BOUGHT.matcher(text);
        if (m.find()) {
            events.add(event(EventType.AH_BIN_SOLD, "buyer", m.group(1), "item", m.group(2), "coins", m.group(3)));
        }

        m = AH_EXPIRED.matcher(text);
        if (m.find()) {
            events.add(event(EventType.AH_EXPIRED, "item", m.group(1)));
        }

        // ── Bazaar ──
        m = BZ_INSTANT_BUY.matcher(text);
        if (m.find()) {
            events.add(event(EventType.BZ_INSTANT_BUY, "quantity", m.group(1), "item", m.group(2), "coins", m.group(3)));
            totalCoinsSpent += parseNumber(m.group(3));
            bzTransactions++;
        }

        m = BZ_INSTANT_SELL.matcher(text);
        if (m.find()) {
            events.add(event(EventType.BZ_INSTANT_SELL, "quantity", m.group(1), "item", m.group(2), "coins", m.group(3)));
            totalCoinsGained += parseNumber(m.group(3));
            bzTransactions++;
        }

        m = BZ_BUY_ORDER.matcher(text);
        if (m.find()) {
            events.add(event(EventType.BZ_BUY_ORDER, "status", m.group(1), "quantity", m.group(2),
                    "item", m.group(3), "price", m.group(4)));
            bzTransactions++;
        }

        m = BZ_SELL_ORDER.matcher(text);
        if (m.find()) {
            events.add(event(EventType.BZ_SELL_ORDER, "status", m.group(1), "quantity", m.group(2),
                    "item", m.group(3), "price", m.group(4)));
            bzTransactions++;
        }

        m = BZ_ORDER_FILLED.matcher(text);
        if (m.find()) {
            events.add(event(EventType.BZ_ORDER_FILLED, "type", m.group(1), "item", m.group(2)));
        }

        // ── Dungeons ──
        if (DUNGEON_COMPLETE.matcher(text).find()) {
            events.add(event(EventType.DUNGEON_COMPLETE));
            dungeonsCompleted++;
        }

        m = DUNGEON_START.matcher(text);
        if (m.find()) {
            events.add(event(EventType.DUNGEON_START, "seconds", m.group(1)));
        }

        m = DUNGEON_SCORE.matcher(text);
        if (m.find()) {
            events.add(event(EventType.DUNGEON_SCORE, "score", m.group(1), "grade", m.group(2)));
        }

        m = DUNGEON_LOOT.matcher(text);
        if (m.find()) {
            events.add(event(EventType.DUNGEON_LOOT, "player", m.group(1), "item", m.group(2)));
        }

        m = DUNGEON_DIED.matcher(text);
        if (m.find()) {
            events.add(event(EventType.DUNGEON_DEATH, "player", m.group(1), "killer", m.group(2)));
        }

        if (DUNGEON_PUZZLE.matcher(text).find()) {
            events.add(event(EventType.DUNGEON_PUZZLE_FAIL));
        }

        m = DUNGEON_MILESTONE.matcher(text);
        if (m.find()) {
            events.add(event(EventType.DUNGEON_MILESTONE, "milestone", m.group(1)));
        }

        // ── Slayer ──
        if (SLAYER_START.matcher(text).find()) {
            events.add(event(EventType.SLAYER_START));
        }

        if (SLAYER_COMPLETE.matcher(text).find()) {
            events.add(event(EventType.SLAYER_COMPLETE));
            slayersCompleted++;
        }

        if (SLAYER_FAIL.matcher(text).find()) {
            events.add(event(EventType.SLAYER_FAIL));
        }

        m = SLAYER_XP.matcher(text);
        if (m.find()) {
            events.add(event(EventType.SLAYER_XP, "xp", m.group(1), "type", m.group(2)));
        }

        // ── Bestiary ──
        m = BESTIARY_LEVEL.matcher(text);
        if (m.find()) {
            events.add(event(EventType.BESTIARY_LEVEL, "mob", m.group(1), "level", m.group(2)));
        }

        m = BESTIARY_KILLS.matcher(text);
        if (m.find()) {
            events.add(event(EventType.BESTIARY_KILLS, "mob", m.group(1),
                    "current", m.group(2), "required", m.group(3)));
        }

        // ── Skills ──
        m = SKILL_XP.matcher(text);
        if (m.find()) {
            events.add(event(EventType.SKILL_XP, "xp", m.group(1), "skill", m.group(2),
                    "current", m.group(3), "required", m.group(4)));
        }

        m = SKILL_LEVEL_UP.matcher(text);
        if (m.find()) {
            events.add(event(EventType.SKILL_LEVEL_UP, "skill", m.group(1), "level", m.group(2)));
        }

        m = COLLECTION_UNLOCK.matcher(text);
        if (m.find()) {
            events.add(event(EventType.COLLECTION_UNLOCK, "collection", m.group(1), "tier", m.group(2)));
        }

        // ── Economy ──
        m = COINS_GAIN.matcher(text);
        if (m.find() && events.isEmpty()) {
            events.add(event(EventType.COINS_GAIN, "coins", m.group(1)));
            totalCoinsGained += parseNumber(m.group(1));
        }

        m = COINS_LOSS.matcher(text);
        if (m.find()) {
            events.add(event(EventType.COINS_LOSS, "coins", m.group(1)));
            totalCoinsSpent += parseNumber(m.group(1));
        }

        if (BANK_INTEREST.matcher(text).find()) {
            events.add(event(EventType.BANK_INTEREST));
        }

        // ── General ──
        m = RARE_DROP.matcher(text);
        if (m.find()) {
            events.add(event(EventType.RARE_DROP, "item", m.group(1), "rarity", m.group(2)));
            rareDrops++;
        }

        m = PET_DROP.matcher(text);
        if (m.find()) {
            events.add(event(EventType.PET_DROP, "pet", m.group(1)));
            rareDrops++;
        }

        if (COMMISSION_COMPLETE.matcher(text).find()) {
            events.add(event(EventType.COMMISSION_COMPLETE));
            commissionsCompleted++;
        }

        if (SERVER_RESTART.matcher(text).find()) {
            events.add(event(EventType.SERVER_RESTART));
        }

        m = LOBBY_JOIN.matcher(text);
        if (m.find()) {
            events.add(event(EventType.LOBBY_JOIN, "server", m.group(1)));
        }

        m = PROFILE_ID.matcher(text);
        if (m.find()) {
            events.add(event(EventType.PROFILE_SWITCH, "profile", m.group(1)));
        }

        // Store and notify
        for (ChatEvent e : events) {
            recentEvents.addFirst(e);
            while (recentEvents.size() > MAX_EVENTS) recentEvents.removeLast();
            for (ChatEventListener l : listeners) {
                try { l.onChatEvent(e); } catch (Exception ex) { LOG.warn("Listener error", ex); }
            }
        }

        return events;
    }

    public List<ChatEvent> getRecentEvents() { return List.copyOf(recentEvents); }

    public List<ChatEvent> getEventsOfType(EventType type) {
        return recentEvents.stream().filter(e -> e.type() == type).toList();
    }

    public Map<String, Object> getSessionStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalCoinsGained", totalCoinsGained);
        stats.put("totalCoinsSpent", totalCoinsSpent);
        stats.put("netProfit", totalCoinsGained - totalCoinsSpent);
        stats.put("ahSales", ahSales);
        stats.put("ahPurchases", ahPurchases);
        stats.put("bzTransactions", bzTransactions);
        stats.put("dungeonsCompleted", dungeonsCompleted);
        stats.put("slayersCompleted", slayersCompleted);
        stats.put("rareDrops", rareDrops);
        stats.put("commissionsCompleted", commissionsCompleted);
        stats.put("totalEvents", recentEvents.size());
        return stats;
    }

    private static ChatEvent event(EventType type, String... pairs) {
        Map<String, String> data = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            data.put(pairs[i], pairs[i + 1]);
        }
        return new ChatEvent(type, Collections.unmodifiableMap(data), Instant.now());
    }

    static double parseNumber(String s) {
        try { return Double.parseDouble(s.replace(",", "")); }
        catch (NumberFormatException e) { return 0; }
    }

    static String stripCodes(String s) {
        return s.replaceAll("§[0-9a-fk-or]", "");
    }
}
