package com.sbvision.market;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AuctionSniper implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AuctionSniper.class);

    private static final String AUCTIONS_URL = "https://api.hypixel.net/v2/skyblock/auctions";
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(20);
    private static final long DEFAULT_SCAN_INTERVAL = 60;

    private final MarketIntelligence market;
    private final ObjectMapper mapper = new ObjectMapper();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            r -> { Thread t = new Thread(r, "ah-sniper"); t.setDaemon(true); return t; });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final List<SniperFilter> filters = new CopyOnWriteArrayList<>();
    private final Deque<AuctionSnipe> recentSnipes = new ConcurrentLinkedDeque<>();
    private final List<SnipeListener> listeners = new CopyOnWriteArrayList<>();
    private HttpClient httpClient;
    private ScheduledFuture<?> task;

    private double minProfitPercent = 15.0;
    private double maxBudget = 5_000_000;
    private int maxResults = 50;
    private static final int MAX_RECENT = 200;

    public AuctionSniper(MarketIntelligence market) {
        this.market = market;
        this.httpClient = HttpClient.newBuilder().connectTimeout(HTTP_TIMEOUT).build();
    }

    public record AuctionSnipe(
            String auctionId,
            String itemName,
            String itemId,
            long binPrice,
            double estimatedValue,
            double profitPercent,
            double estimatedProfit,
            String tier,
            Instant foundAt
    ) {
        public boolean isProfitable() { return profitPercent > 0; }
    }

    public record SniperFilter(String itemPattern, double maxPrice, double minProfitPct) {
        public boolean matches(String itemName, long price, double profitPct) {
            boolean nameMatch = itemPattern.isEmpty()
                    || itemName.toLowerCase().contains(itemPattern.toLowerCase());
            return nameMatch && price <= maxPrice && profitPct >= minProfitPct;
        }
    }

    public interface SnipeListener {
        void onSnipeFound(AuctionSnipe snipe);
    }

    public void addListener(SnipeListener listener) { listeners.add(listener); }
    public void removeListener(SnipeListener listener) { listeners.remove(listener); }

    public void addFilter(SniperFilter filter) { filters.add(filter); }
    public void clearFilters() { filters.clear(); }
    public List<SniperFilter> getFilters() { return List.copyOf(filters); }

    public void setMinProfitPercent(double pct) { this.minProfitPercent = pct; }
    public double getMinProfitPercent() { return minProfitPercent; }
    public void setMaxBudget(double budget) { this.maxBudget = budget; }
    public double getMaxBudget() { return maxBudget; }

    public void start() {
        if (running.compareAndSet(false, true)) {
            LOG.info("AH Sniper started (scan interval={}s, minProfit={}%, budget={})",
                    DEFAULT_SCAN_INTERVAL, minProfitPercent, maxBudget);
            task = scheduler.scheduleAtFixedRate(this::scanSafely, 0, DEFAULT_SCAN_INTERVAL, TimeUnit.SECONDS);
        }
    }

    public void stop() {
        if (running.compareAndSet(true, false)) {
            if (task != null) { task.cancel(false); task = null; }
            LOG.info("AH Sniper stopped");
        }
    }

    public boolean isRunning() { return running.get(); }

    public List<AuctionSnipe> getRecentSnipes() { return List.copyOf(recentSnipes); }

    public List<AuctionSnipe> getTopSnipes(int limit) {
        return recentSnipes.stream()
                .sorted(Comparator.comparingDouble(AuctionSnipe::profitPercent).reversed())
                .limit(limit)
                .toList();
    }

    public List<AuctionSnipe> scanAuctions(List<RawAuction> auctions) {
        List<AuctionSnipe> found = new ArrayList<>();

        for (RawAuction auction : auctions) {
            if (!auction.bin()) continue;
            if (auction.price() > maxBudget) continue;

            double estimatedValue = estimateValue(auction.itemId(), auction.itemName(), auction.tier());
            if (estimatedValue <= 0) continue;

            double profit = estimatedValue - auction.price();
            double profitPct = (profit / auction.price()) * 100;

            if (profitPct < minProfitPercent) continue;

            if (!filters.isEmpty()) {
                boolean passesFilter = filters.stream()
                        .anyMatch(f -> f.matches(auction.itemName(), auction.price(), profitPct));
                if (!passesFilter) continue;
            }

            AuctionSnipe snipe = new AuctionSnipe(
                    auction.auctionId(), auction.itemName(), auction.itemId(),
                    auction.price(), estimatedValue, profitPct, profit,
                    auction.tier(), Instant.now()
            );
            found.add(snipe);

            recentSnipes.addFirst(snipe);
            while (recentSnipes.size() > MAX_RECENT) recentSnipes.removeLast();

            for (SnipeListener l : listeners) {
                try { l.onSnipeFound(snipe); } catch (Exception e) { LOG.warn("Listener error", e); }
            }
        }

        found.sort(Comparator.comparingDouble(AuctionSnipe::profitPercent).reversed());
        if (found.size() > maxResults) found = new ArrayList<>(found.subList(0, maxResults));

        LOG.debug("AH scan: {} auctions checked, {} snipes found", auctions.size(), found.size());
        return found;
    }

    public record RawAuction(String auctionId, String itemName, String itemId,
                             long price, boolean bin, String tier) {}

    double estimateValue(String itemId, String itemName, String tier) {
        Optional<Double> bazaarPrice = market.sellPrice(itemId.toLowerCase());
        if (bazaarPrice.isPresent()) return bazaarPrice.get();

        Optional<MarketData> data = market.data(itemId.toLowerCase());
        if (data.isPresent()) return data.get().buyPrice();

        return estimateByTier(tier);
    }

    private double estimateByTier(String tier) {
        return switch (tier.toUpperCase()) {
            case "COMMON" -> 5_000;
            case "UNCOMMON" -> 15_000;
            case "RARE" -> 50_000;
            case "EPIC" -> 200_000;
            case "LEGENDARY" -> 1_000_000;
            case "MYTHIC" -> 5_000_000;
            case "DIVINE" -> 10_000_000;
            case "SPECIAL" -> 3_000_000;
            case "VERY_SPECIAL" -> 8_000_000;
            default -> 0;
        };
    }

    private void scanSafely() {
        try {
            doScan();
        } catch (Exception e) {
            LOG.error("AH scan failed: {}", e.getMessage(), e);
        }
    }

    private void doScan() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(AUCTIONS_URL + "?page=0"))
                .timeout(HTTP_TIMEOUT)
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 429) { LOG.warn("AH API rate limited"); return; }
        if (response.statusCode() != 200) { LOG.warn("AH API returned {}", response.statusCode()); return; }

        JsonNode root = mapper.readTree(response.body());
        if (!root.path("success").asBoolean(false)) return;

        JsonNode auctionsNode = root.path("auctions");
        if (!auctionsNode.isArray()) return;

        List<RawAuction> raw = new ArrayList<>();
        for (JsonNode a : auctionsNode) {
            if (!a.path("bin").asBoolean(false)) continue;
            raw.add(new RawAuction(
                    a.path("uuid").asText(""),
                    a.path("item_name").asText("Unknown"),
                    a.path("item_id").asText(a.path("item_name").asText("unknown").toUpperCase().replace(' ', '_')),
                    a.path("starting_bid").asLong(0),
                    true,
                    a.path("tier").asText("COMMON")
            ));
        }

        scanAuctions(raw);
    }

    @Override
    public void close() {
        stop();
        scheduler.shutdownNow();
    }
}
