package com.sbvision.discord;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.*;

/**
 * Sends rich embed notifications to a Discord webhook.
 */
public final class WebhookNotifier implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(WebhookNotifier.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final String webhookUrl;
    private final HttpClient http;
    private final ExecutorService sender = Executors.newSingleThreadExecutor(
            r -> { Thread t = new Thread(r, "discord-webhook"); t.setDaemon(true); return t; });
    private final int rateLimitPerMinute;
    private final java.util.Deque<Instant> recentSends = new ConcurrentLinkedDeque<>();

    public WebhookNotifier(String webhookUrl, int rateLimitPerMinute) {
        this.webhookUrl = webhookUrl;
        this.rateLimitPerMinute = rateLimitPerMinute;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    public void send(String title, String description, int color) {
        sender.submit(() -> doSend(title, description, color));
    }

    public void sendInfo(String title, String description) { send(title, description, 0x3498DB); }
    public void sendSuccess(String title, String description) { send(title, description, 0x2ECC71); }
    public void sendWarning(String title, String description) { send(title, description, 0xF39C12); }
    public void sendError(String title, String description) { send(title, description, 0xE74C3C); }

    private void doSend(String title, String description, int color) {
        if (webhookUrl == null || webhookUrl.isBlank()) return;
        if (!checkRateLimit()) {
            LOG.debug("Rate limited, skipping webhook");
            return;
        }
        try {
            ObjectNode embed = JSON.createObjectNode();
            embed.put("title", title);
            embed.put("description", description);
            embed.put("color", color);
            embed.put("timestamp", Instant.now().toString());

            ObjectNode footer = JSON.createObjectNode();
            footer.put("text", "SkyBlock AI");
            embed.set("footer", footer);

            ObjectNode body = JSON.createObjectNode();
            ArrayNode embeds = body.putArray("embeds");
            embeds.add(embed);

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(webhookUrl))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                    .timeout(Duration.ofSeconds(10))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 400) {
                LOG.warn("Webhook returned {}: {}", resp.statusCode(), resp.body());
            }
        } catch (Exception e) {
            LOG.warn("Webhook send failed: {}", e.getMessage());
        }
    }

    private boolean checkRateLimit() {
        Instant cutoff = Instant.now().minusSeconds(60);
        while (!recentSends.isEmpty() && recentSends.peekLast().isBefore(cutoff)) recentSends.removeLast();
        if (recentSends.size() >= rateLimitPerMinute) return false;
        recentSends.addFirst(Instant.now());
        return true;
    }

    @Override
    public void close() {
        sender.shutdownNow();
    }
}
