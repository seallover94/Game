package com.sbvision.market;

import java.time.Instant;

public record MarketData(
        String itemId,
        double buyPrice,
        double sellPrice,
        double buyVolume,
        double sellVolume,
        Instant lastUpdated,
        DataSource source
) {
    public enum DataSource { BAZAAR_API, AUCTION_API, MANUAL, ESTIMATED }

    public double spread() { return buyPrice - sellPrice; }
    public double spreadPercent() { return sellPrice > 0 ? spread() / sellPrice * 100 : 0; }
}
