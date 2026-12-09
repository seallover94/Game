package com.sbvision.models;

import com.sbvision.recognition.Activity;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Maps detector class labels to the activity they are evidence for. Labels may use an explicit
 * prefix ("mining_", "fishing_", "farming_") or one of the well-known names below.
 */
public final class LabelTaxonomy {
    private static final Map<String, Activity> KNOWN = Map.ofEntries(
            Map.entry("bobber", Activity.FISHING), Map.entry("bite_alert", Activity.FISHING),
            Map.entry("sea_creature", Activity.FISHING), Map.entry("fishing_rod", Activity.FISHING),
            Map.entry("catch_notification", Activity.FISHING), Map.entry("fishing_hook", Activity.FISHING),
            Map.entry("ruby", Activity.MINING), Map.entry("amber", Activity.MINING), Map.entry("topaz", Activity.MINING),
            Map.entry("jade", Activity.MINING), Map.entry("sapphire", Activity.MINING), Map.entry("amethyst", Activity.MINING),
            Map.entry("jasper", Activity.MINING), Map.entry("opal", Activity.MINING), Map.entry("gemstone", Activity.MINING),
            Map.entry("mithril", Activity.MINING), Map.entry("titanium", Activity.MINING), Map.entry("ore", Activity.MINING),
            Map.entry("pickaxe", Activity.MINING), Map.entry("drill", Activity.MINING), Map.entry("block_crack", Activity.MINING),
            Map.entry("wheat", Activity.FARMING), Map.entry("carrot", Activity.FARMING), Map.entry("potato", Activity.FARMING),
            Map.entry("pumpkin", Activity.FARMING), Map.entry("melon", Activity.FARMING), Map.entry("sugar_cane", Activity.FARMING),
            Map.entry("cactus", Activity.FARMING), Map.entry("cocoa", Activity.FARMING), Map.entry("nether_wart", Activity.FARMING),
            Map.entry("mushroom", Activity.FARMING), Map.entry("farmland", Activity.FARMING), Map.entry("hoe", Activity.FARMING),
            Map.entry("crop", Activity.FARMING),
            Map.entry("mob", Activity.COMBAT), Map.entry("mob_nametag", Activity.COMBAT), Map.entry("damage_number", Activity.COMBAT),
            Map.entry("boss_bar", Activity.COMBAT), Map.entry("zombie", Activity.COMBAT), Map.entry("skeleton", Activity.COMBAT),
            Map.entry("spider", Activity.COMBAT), Map.entry("enderman", Activity.COMBAT), Map.entry("wolf", Activity.COMBAT),
            Map.entry("blaze", Activity.COMBAT), Map.entry("slayer_boss", Activity.COMBAT), Map.entry("sword", Activity.COMBAT),
            Map.entry("bow", Activity.COMBAT), Map.entry("combat", Activity.COMBAT));

    private LabelTaxonomy() {}

    public static Optional<Activity> activityOf(String label) {
        if (label == null) return Optional.empty();
        String l = label.toLowerCase(Locale.ROOT);
        if (l.startsWith("mining_")) return Optional.of(Activity.MINING);
        if (l.startsWith("fishing_")) return Optional.of(Activity.FISHING);
        if (l.startsWith("farming_") || l.startsWith("crop_")) return Optional.of(Activity.FARMING);
        if (l.startsWith("combat_") || l.startsWith("mob_")) return Optional.of(Activity.COMBAT);
        if (l.endsWith("_ore")) return Optional.of(Activity.MINING);
        return Optional.ofNullable(KNOWN.get(l));
    }
}
