package com.sbvision.inventory;

import java.time.Instant;

public record InventoryItem(
        int slot,
        String name,
        String itemId,
        int quantity,
        double estimatedValue,
        boolean valuable,
        Instant firstSeen
) {
    public double totalValue() { return estimatedValue * quantity; }
}
