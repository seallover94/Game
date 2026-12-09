package com.sbvision.knowledge;

public record SkyBlockItem(
        String id,
        String name,
        Category category,
        double baseValue,
        double xpPerUnit,
        double averageCollectionRate,
        String location,
        String requirement
) {
    public enum Category {
        ORE, GEMSTONE, CROP, FISH, SEA_CREATURE, TOOL, ARMOR, WEAPON, ACCESSORY, BAIT, MISC
    }
}
