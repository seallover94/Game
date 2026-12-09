package com.sbvision.brain;

import com.sbvision.recognition.Activity;
import java.util.List;

/**
 * Snapshot of everything the AI knows about the current game state.
 */
public record GameSituation(
        Activity detectedActivity,
        double activityConfidence,
        String currentLocation,
        long coinsCollected,
        long expGained,
        int inventorySlotsFilled,
        boolean inventoryFull,
        List<String> availableEquipment
) {
    public static GameSituation unknown() {
        return new GameSituation(Activity.UNKNOWN, 0, "Unknown", 0, 0, 0, false, List.of());
    }
}
