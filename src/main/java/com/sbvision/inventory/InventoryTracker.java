package com.sbvision.inventory;

import com.sbvision.market.MarketIntelligence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks inventory state: items, quantities, capacity, and valuable items.
 */
public final class InventoryTracker {
    private static final Logger LOG = LoggerFactory.getLogger(InventoryTracker.class);
    private static final int MAX_SLOTS = 36;
    private static final double VALUABLE_THRESHOLD = 100_000;

    private final Map<Integer, InventoryItem> slots = new ConcurrentHashMap<>();
    private final MarketIntelligence market;
    private volatile int filledSlots = 0;
    private volatile boolean inventoryFull = false;

    public InventoryTracker(MarketIntelligence market) {
        this.market = Objects.requireNonNull(market);
    }

    public void setItem(int slot, String name, String itemId, int quantity) {
        double price = market.sellPrice(itemId).orElse(0.0);
        boolean valuable = price * quantity >= VALUABLE_THRESHOLD;
        InventoryItem item = new InventoryItem(slot, name, itemId, quantity, price, valuable, Instant.now());
        slots.put(slot, item);
        recalculate();
    }

    public void clearSlot(int slot) {
        slots.remove(slot);
        recalculate();
    }

    public void clear() {
        slots.clear();
        recalculate();
    }

    private void recalculate() {
        filledSlots = slots.size();
        inventoryFull = filledSlots >= MAX_SLOTS;
    }

    public Optional<InventoryItem> slot(int slot) { return Optional.ofNullable(slots.get(slot)); }
    public Map<Integer, InventoryItem> allSlots() { return Collections.unmodifiableMap(slots); }
    public int filledSlots() { return filledSlots; }
    public int emptySlots() { return MAX_SLOTS - filledSlots; }
    public boolean isFull() { return inventoryFull; }

    public double totalValue() {
        return slots.values().stream().mapToDouble(InventoryItem::totalValue).sum();
    }

    public List<InventoryItem> valuableItems() {
        return slots.values().stream().filter(InventoryItem::valuable).toList();
    }

    public Map<String, Integer> itemCounts() {
        Map<String, Integer> counts = new TreeMap<>();
        slots.values().forEach(i -> counts.merge(i.name(), i.quantity(), Integer::sum));
        return counts;
    }
}
