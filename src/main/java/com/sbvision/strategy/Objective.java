package com.sbvision.strategy;

public enum Objective {
    MAX_COINS_PER_HOUR("Maximum coins per hour"),
    MAX_XP_PER_HOUR("Maximum experience per hour"),
    MINING_PROGRESSION("Mining skill progression"),
    FISHING_PROGRESSION("Fishing skill progression"),
    FARMING_PROGRESSION("Farming skill progression"),
    SPECIFIC_RESOURCE("Collect a specific resource"),
    BALANCED("Balanced progression across skills");

    private final String description;
    Objective(String description) { this.description = description; }
    public String description() { return description; }
}
