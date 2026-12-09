package com.sbvision.memory;

import java.time.Instant;

public record StrategyOutcome(
        String strategyName,
        Instant startTime,
        Instant endTime,
        long coinsCollected,
        long expGained,
        double actualCoinsPerHour
) {}
