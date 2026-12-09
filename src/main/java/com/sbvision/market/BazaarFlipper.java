package com.sbvision.market;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.*;

/**
 * Detects profitable bazaar flip opportunities by analyzing buy/sell spreads,
 * volume, and historical trends. Ranks flips by estimated profit per hour
 * accounting for order fill time.
 */
public class BazaarFlipper {
    private static final Logger LOG = LoggerFactory.getLogger(BazaarFlipper.class);

    private final MarketIntelligence market;
    private double minProfitMargin = 0.02;
    private double minVolumePerDay = 1000;
    private double budget = 1_000_000;

    public BazaarFlipper(MarketIntelligence market) {
        this.market = Objects.requireNonNull(market);
    }

    public record FlipOpportunity(
            String itemId,
            double buyPrice,
            double sellPrice,
            double spread,
            double marginPercent,
            double buyVolume,
            double sellVolume,
            double estimatedProfitPerFlip,
            double estimatedFlipsPerHour,
            double estimatedProfitPerHour,
            Instant timestamp
    ) implements Comparable<FlipOpportunity> {
        @Override
        public int compareTo(FlipOpportunity o) {
            return Double.compare(o.estimatedProfitPerHour, this.estimatedProfitPerHour);
        }
    }

    public List<FlipOpportunity> findOpportunities() {
        List<FlipOpportunity> opportunities = new ArrayList<>();
        Map<String, MarketData> prices = market.allPrices();

        for (var entry : prices.entrySet()) {
            String itemId = entry.getKey();
            MarketData data = entry.getValue();

            double buy = data.buyPrice();
            double sell = data.sellPrice();
            if (buy <= 0 || sell <= 0 || buy >= sell) continue;

            double spread = sell - buy;
            double marginPct = spread / buy;
            if (marginPct < minProfitMargin) continue;

            double buyVol = data.buyVolume();
            double sellVol = data.sellVolume();
            double minVol = Math.min(buyVol, sellVol);
            if (minVol < minVolumePerDay) continue;

            int quantity = (int) Math.min(budget / buy, minVol / 24.0);
            if (quantity <= 0) continue;

            double profitPerFlip = spread * quantity;
            double avgFillTimeHours = estimateFillTime(minVol, quantity);
            double flipsPerHour = avgFillTimeHours > 0 ? 1.0 / avgFillTimeHours : 0;
            double profitPerHour = profitPerFlip * flipsPerHour;

            opportunities.add(new FlipOpportunity(
                    itemId, buy, sell, spread, marginPct,
                    buyVol, sellVol,
                    profitPerFlip, flipsPerHour, profitPerHour,
                    Instant.now()
            ));
        }

        Collections.sort(opportunities);
        return opportunities;
    }

    public List<FlipOpportunity> topFlips(int limit) {
        List<FlipOpportunity> all = findOpportunities();
        return all.subList(0, Math.min(limit, all.size()));
    }

    public Optional<FlipOpportunity> bestFlip() {
        List<FlipOpportunity> flips = findOpportunities();
        return flips.isEmpty() ? Optional.empty() : Optional.of(flips.getFirst());
    }

    private double estimateFillTime(double dailyVolume, int quantity) {
        if (dailyVolume <= 0) return 24;
        double fractionOfDaily = quantity / dailyVolume;
        return Math.max(0.01, fractionOfDaily * 24 * 1.5);
    }

    public void setBudget(double budget) { this.budget = budget; }
    public void setMinProfitMargin(double margin) { this.minProfitMargin = margin; }
    public void setMinVolumePerDay(double volume) { this.minVolumePerDay = volume; }
    public double budget() { return budget; }
    public double minProfitMargin() { return minProfitMargin; }
}
