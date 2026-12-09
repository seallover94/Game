package com.sbvision.knowledge;

import java.util.List;

public record FishingLocationInfo(
        String name,
        double estimatedCoinsPerHour,
        double estimatedXpPerHour,
        String requirement,
        List<String> creatures,
        List<String> rareCreatures
) {}
