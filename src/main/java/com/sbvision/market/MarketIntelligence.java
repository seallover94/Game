package com.sbvision.market;

import com.sbvision.database.Database;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/**
 * Market analysis: tracks bazaar/auction prices, calculates profitability,
 * and identifies trends. Uses Hypixel API when configured.
 */
public final class MarketIntelligence implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(MarketIntelligence.class);

    private final Map<String, MarketData> currentPrices = new ConcurrentHashMap<>();
    private final Deque<MarketSnapshot> history = new ConcurrentLinkedDeque<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            r -> { Thread t = new Thread(r, "market-intel"); t.setDaemon(true); return t; });
    private final String apiKey;
    private static final int MAX_HISTORY = 1000;
    private volatile HypixelApiFetcher liveFetcher;

    public MarketIntelligence(String apiKey) {
        this.apiKey = apiKey;
        loadEstimatedPrices();
    }

    private void loadEstimatedPrices() {
        setPrice("mithril", 10, 8);
        setPrice("titanium", 50, 40);
        setPrice("ruby", 200, 170);
        setPrice("jade", 180, 150);
        setPrice("amber", 160, 130);
        setPrice("sapphire", 220, 185);
        setPrice("amethyst", 150, 120);
        setPrice("topaz", 190, 160);
        setPrice("hard_stone", 1, 0.5);
        setPrice("glacite", 30, 24);
        setPrice("wheat", 6, 4);
        setPrice("carrot", 3, 2);
        setPrice("potato", 3, 2);
        setPrice("sugar_cane", 5, 3.5);
        setPrice("nether_wart", 4, 2.8);
        setPrice("pumpkin", 10, 7);
        setPrice("melon", 4, 2.5);
        setPrice("cactus", 3, 2);
        setPrice("cocoa_beans", 5, 3.5);
        setPrice("mushroom", 10, 7);
    }

    private void setPrice(String id, double buy, double sell) {
        currentPrices.put(id, new MarketData(id, buy, sell, 0, 0,
                Instant.now(), MarketData.DataSource.ESTIMATED));
    }

    public void updatePrice(String itemId, double buyPrice, double sellPrice,
                            double buyVol, double sellVol, MarketData.DataSource source) {
        MarketData data = new MarketData(itemId, buyPrice, sellPrice, buyVol, sellVol, Instant.now(), source);
        currentPrices.put(itemId, data);
        addHistory(new MarketSnapshot(itemId, buyPrice, sellPrice, Instant.now()));
    }

    public Optional<Double> buyPrice(String itemId) {
        MarketData d = currentPrices.get(itemId);
        return d != null ? Optional.of(d.buyPrice()) : Optional.empty();
    }

    public Optional<Double> sellPrice(String itemId) {
        MarketData d = currentPrices.get(itemId);
        return d != null ? Optional.of(d.sellPrice()) : Optional.empty();
    }

    public Optional<MarketData> data(String itemId) {
        return Optional.ofNullable(currentPrices.get(itemId));
    }

    public Map<String, MarketData> allPrices() {
        return Collections.unmodifiableMap(currentPrices);
    }

    public double estimateProfit(String itemId, double collectionRate, Duration duration) {
        double hours = duration.toSeconds() / 3600.0;
        double price = sellPrice(itemId).orElse(0.0);
        return price * collectionRate * hours;
    }

    public List<MarketSnapshot> priceHistory(String itemId) {
        return history.stream().filter(s -> s.itemId().equals(itemId)).toList();
    }

    private void addHistory(MarketSnapshot s) {
        history.addFirst(s);
        while (history.size() > MAX_HISTORY) history.removeLast();
    }

    /**
     * Creates and starts a {@link HypixelApiFetcher} to pull live bazaar prices
     * on a 5-minute schedule. If a fetcher is already running this is a no-op.
     */
    public void startLiveFetching() {
        if (liveFetcher == null) {
            liveFetcher = new HypixelApiFetcher(this);
            liveFetcher.start();
            LOG.info("Live Hypixel bazaar fetching started");
        }
    }

    /**
     * Stops live fetching if it is running. The fetcher can be restarted
     * by calling {@link #startLiveFetching()} again.
     */
    public void stopLiveFetching() {
        HypixelApiFetcher f = liveFetcher;
        if (f != null) {
            f.stop();
            LOG.info("Live Hypixel bazaar fetching stopped");
        }
    }

    @Override
    public void close() {
        HypixelApiFetcher f = liveFetcher;
        if (f != null) {
            f.close();
            liveFetcher = null;
        }
        scheduler.shutdownNow();
    }

    public record MarketSnapshot(String itemId, double buyPrice, double sellPrice, Instant timestamp) {}
}
