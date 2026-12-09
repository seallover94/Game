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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Fetches live bazaar prices from the Hypixel API and feeds them into
 * {@link MarketIntelligence}. The bazaar endpoint requires no API key.
 *
 * <p>Lifecycle: call {@link #start()} to begin periodic fetching, {@link #stop()}
 * to pause, and {@link #close()} to release all resources.</p>
 */
public final class HypixelApiFetcher implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(HypixelApiFetcher.class);

    private static final String BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar";
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(15);
    private static final long DEFAULT_INTERVAL_SECONDS = 300; // 5 minutes

    // Internal item ID -> Hypixel product ID
    private static final Map<String, String> ID_MAP;

    static {
        Map<String, String> m = new LinkedHashMap<>();
        // Mining
        m.put("mithril",     "MITHRIL_ORE");
        m.put("titanium",    "TITANIUM_ORE");
        m.put("hard_stone",  "HARD_STONE");
        m.put("glacite",     "GLACITE");
        // Gems
        m.put("ruby",        "ROUGH_RUBY_GEM");
        m.put("jade",        "ROUGH_JADE_GEM");
        m.put("amber",       "ROUGH_AMBER_GEM");
        m.put("sapphire",    "ROUGH_SAPPHIRE_GEM");
        m.put("amethyst",    "ROUGH_AMETHYST_GEM");
        m.put("topaz",       "ROUGH_TOPAZ_GEM");
        // Farming
        m.put("wheat",       "WHEAT");
        m.put("carrot",      "CARROT_ITEM");
        m.put("potato",      "POTATO_ITEM");
        m.put("sugar_cane",  "SUGAR_CANE");
        m.put("nether_wart", "NETHER_STALK");
        m.put("pumpkin",     "PUMPKIN");
        m.put("melon",       "MELON");
        m.put("cactus",      "CACTUS");
        m.put("cocoa_beans", "INK_SACK:3");
        m.put("mushroom",    "BROWN_MUSHROOM");
        ID_MAP = Collections.unmodifiableMap(m);
    }

    private final MarketIntelligence market;
    private final long intervalSeconds;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient;
    private final ScheduledExecutorService scheduler;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private ScheduledFuture<?> task;

    /**
     * Creates a fetcher with the default 5-minute interval.
     */
    public HypixelApiFetcher(MarketIntelligence market) {
        this(market, DEFAULT_INTERVAL_SECONDS);
    }

    /**
     * Creates a fetcher with a custom interval.
     *
     * @param market          the market intelligence instance to update
     * @param intervalSeconds seconds between fetches (minimum 60)
     */
    public HypixelApiFetcher(MarketIntelligence market, long intervalSeconds) {
        this.market = market;
        this.intervalSeconds = Math.max(60, intervalSeconds);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(HTTP_TIMEOUT)
                .build();
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "hypixel-api-fetcher");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Starts periodic fetching. The first fetch runs immediately.
     * Calling start() when already running is a no-op.
     */
    public void start() {
        if (running.compareAndSet(false, true)) {
            LOG.info("Starting Hypixel bazaar fetcher (interval={}s)", intervalSeconds);
            task = scheduler.scheduleAtFixedRate(this::fetchSafely, 0, intervalSeconds, TimeUnit.SECONDS);
        }
    }

    /**
     * Stops periodic fetching but keeps resources alive so it can be restarted.
     */
    public void stop() {
        if (running.compareAndSet(true, false)) {
            LOG.info("Stopping Hypixel bazaar fetcher");
            if (task != null) {
                task.cancel(false);
                task = null;
            }
        }
    }

    /**
     * Stops fetching and releases all resources. Cannot be restarted after close.
     */
    @Override
    public void close() {
        stop();
        scheduler.shutdownNow();
        LOG.info("Hypixel bazaar fetcher closed");
    }

    /** Returns true if the fetcher is currently running periodic fetches. */
    public boolean isRunning() {
        return running.get();
    }

    /** Returns the unmodifiable internal-to-Hypixel ID mapping. */
    public static Map<String, String> getIdMapping() {
        return ID_MAP;
    }

    /**
     * Performs a single fetch. Called by the scheduler but can also be invoked
     * manually for an immediate refresh.
     */
    public void fetchOnce() {
        fetchSafely();
    }

    private void fetchSafely() {
        try {
            doFetch();
        } catch (Exception e) {
            LOG.error("Bazaar fetch failed: {}", e.getMessage(), e);
        }
    }

    private void doFetch() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BAZAAR_URL))
                .timeout(HTTP_TIMEOUT)
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() == 429) {
            LOG.warn("Hypixel API rate limited (429), will retry next interval");
            return;
        }
        if (response.statusCode() != 200) {
            LOG.warn("Hypixel API returned HTTP {}", response.statusCode());
            return;
        }

        JsonNode root = mapper.readTree(response.body());

        if (!root.path("success").asBoolean(false)) {
            LOG.warn("Hypixel API returned success=false");
            return;
        }

        JsonNode products = root.path("products");
        if (products.isMissingNode()) {
            LOG.warn("Hypixel API response missing 'products' field");
            return;
        }

        int updated = 0;
        for (Map.Entry<String, String> entry : ID_MAP.entrySet()) {
            String internalId = entry.getKey();
            String hypixelId = entry.getValue();

            JsonNode product = products.path(hypixelId);
            if (product.isMissingNode()) {
                LOG.debug("Product {} not found in bazaar response", hypixelId);
                continue;
            }

            JsonNode qs = product.path("quick_status");
            if (qs.isMissingNode()) {
                LOG.debug("Product {} missing quick_status", hypixelId);
                continue;
            }

            double buyPrice = qs.path("buyPrice").asDouble(0);
            double sellPrice = qs.path("sellPrice").asDouble(0);
            double buyVolume = qs.path("buyVolume").asDouble(0);
            double sellVolume = qs.path("sellVolume").asDouble(0);

            market.updatePrice(internalId, buyPrice, sellPrice,
                    buyVolume, sellVolume, MarketData.DataSource.BAZAAR_API);
            updated++;
        }

        LOG.info("Bazaar fetch complete: updated {}/{} items", updated, ID_MAP.size());
    }
}
