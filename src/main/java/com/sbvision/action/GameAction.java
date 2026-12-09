package com.sbvision.action;

import java.time.Duration;

/**
 * A high-level game action the AI can perform (mine, fish, walk, etc.)
 */
public record GameAction(
        Type type,
        String description,
        Duration estimatedDuration,
        int priority
) {
    public enum Type {
        MINE_BLOCK, CAST_ROD, REEL_IN, HARVEST_CROP, WALK_TO, OPEN_MENU,
        SELL_ITEMS, CHANGE_EQUIPMENT, WAIT, NAVIGATE, USE_ITEM
    }

    public static GameAction mine() {
        return new GameAction(Type.MINE_BLOCK, "Mine block", Duration.ofSeconds(2), 5);
    }

    public static GameAction castRod() {
        return new GameAction(Type.CAST_ROD, "Cast fishing rod", Duration.ofSeconds(1), 5);
    }

    public static GameAction reelIn() {
        return new GameAction(Type.REEL_IN, "Reel in catch", Duration.ofMillis(500), 8);
    }

    public static GameAction harvest() {
        return new GameAction(Type.HARVEST_CROP, "Harvest crop", Duration.ofMillis(200), 5);
    }

    public static GameAction walkTo(String destination) {
        return new GameAction(Type.WALK_TO, "Walk to " + destination, Duration.ofSeconds(10), 3);
    }

    public static GameAction sellItems() {
        return new GameAction(Type.SELL_ITEMS, "Sell items to NPC", Duration.ofSeconds(5), 7);
    }

    public static GameAction wait(Duration duration) {
        return new GameAction(Type.WAIT, "Wait", duration, 1);
    }
}
