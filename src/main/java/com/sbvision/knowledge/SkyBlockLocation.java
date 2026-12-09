package com.sbvision.knowledge;

import java.util.List;

public record SkyBlockLocation(
        String id,
        String name,
        String description,
        List<String> availableActivities
) {}
