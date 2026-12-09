package com.sbvision.memory;

import com.sbvision.recognition.Activity;
import java.time.Instant;

public record Decision(
        Instant timestamp,
        String strategyName,
        Activity activity,
        String reason,
        double confidence,
        double estimatedCoinsPerHour,
        boolean wasSwitch
) {}
