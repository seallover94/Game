package com.sbvision.knowledge;

import java.util.List;

public record EquipmentInfo(
        String id,
        String name,
        SkyBlockItem.Category category,
        String description,
        List<String> stats,
        String requirement,
        double estimatedValue
) {}
