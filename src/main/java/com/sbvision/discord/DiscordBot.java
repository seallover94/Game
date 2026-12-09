package com.sbvision.discord;

import com.sbvision.brain.AiBrain;
import com.sbvision.inventory.InventoryTracker;
import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.market.MarketIntelligence;
import com.sbvision.memory.MemoryStore;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.strategy.Objective;
import com.sbvision.strategy.Strategy;
import com.sbvision.strategy.StrategyManager;
import com.sbvision.brain.GameSituation;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Activity;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Full Discord bot with slash commands and conversational AI responses.
 */
public final class DiscordBot extends ListenerAdapter implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(DiscordBot.class);

    private final DiscordConfig config;
    private final AiBrain brain;
    private final StrategyManager strategyManager;
    private final KnowledgeBase knowledge;
    private final MarketIntelligence market;
    private final MemoryStore memory;
    private final InventoryTracker inventory;
    private final Supplier<RecognitionResult> latestResult;
    private JDA jda;

    public DiscordBot(DiscordConfig config, AiBrain brain, StrategyManager strategyManager,
                      KnowledgeBase knowledge, MarketIntelligence market, MemoryStore memory,
                      InventoryTracker inventory, Supplier<RecognitionResult> latestResult) {
        this.config = config;
        this.brain = brain;
        this.strategyManager = strategyManager;
        this.knowledge = knowledge;
        this.market = market;
        this.memory = memory;
        this.inventory = inventory;
        this.latestResult = latestResult;
    }

    public void start() throws Exception {
        if (config.botToken == null || config.botToken.isBlank()) {
            LOG.warn("Discord bot token not configured, skipping bot startup");
            return;
        }
        jda = JDABuilder.createLight(config.botToken, GatewayIntent.GUILD_MESSAGES, GatewayIntent.MESSAGE_CONTENT)
                .addEventListeners(this)
                .setActivity(Activity.playing("Hypixel SkyBlock"))
                .build()
                .awaitReady();

        jda.updateCommands().addCommands(
                Commands.slash("status", "View current AI status"),
                Commands.slash("start", "Start the AI"),
                Commands.slash("pause", "Pause the AI"),
                Commands.slash("resume", "Resume the AI"),
                Commands.slash("stop", "Stop the AI safely"),
                Commands.slash("mining", "Select mining activity"),
                Commands.slash("fishing", "Select fishing activity"),
                Commands.slash("farming", "Select farming activity"),
                Commands.slash("inventory", "View inventory"),
                Commands.slash("stats", "View statistics"),
                Commands.slash("location", "View current location"),
                Commands.slash("strategy", "View current strategy"),
                Commands.slash("best_mining", "Best mining recommendation"),
                Commands.slash("best_fishing", "Best fishing recommendation"),
                Commands.slash("best_farming", "Best farming recommendation"),
                Commands.slash("best_profit", "Compare coins per hour"),
                Commands.slash("market", "View market prices"),
                Commands.slash("recommend", "Get AI recommendation"),
                Commands.slash("help", "View available commands")
        ).queue();
        LOG.info("Discord bot connected");
    }

    private boolean isAuthorized(String userId) {
        return config.authorizedUserIds.isEmpty() || config.authorizedUserIds.contains(userId);
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        if (!isAuthorized(event.getUser().getId())) {
            event.reply("You are not authorized to use this bot.").setEphemeral(true).queue();
            return;
        }
        try {
            switch (event.getName()) {
                case "status" -> handleStatus(event);
                case "start" -> { brain.start(); event.reply("AI started.").queue(); }
                case "pause" -> { brain.pause(); event.reply("AI paused.").queue(); }
                case "resume" -> { brain.start(); event.reply("AI resumed.").queue(); }
                case "stop" -> { brain.stop(); event.reply("AI stopped.").queue(); }
                case "mining" -> { brain.setObjective(Objective.MINING_PROGRESSION); event.reply("Switched to mining.").queue(); }
                case "fishing" -> { brain.setObjective(Objective.FISHING_PROGRESSION); event.reply("Switched to fishing.").queue(); }
                case "farming" -> { brain.setObjective(Objective.FARMING_PROGRESSION); event.reply("Switched to farming.").queue(); }
                case "inventory" -> handleInventory(event);
                case "stats" -> handleStats(event);
                case "location" -> handleLocation(event);
                case "strategy" -> handleStrategy(event);
                case "best_mining" -> handleBestMining(event);
                case "best_fishing" -> handleBestFishing(event);
                case "best_farming" -> handleBestFarming(event);
                case "best_profit" -> handleBestProfit(event);
                case "market" -> handleMarket(event);
                case "recommend" -> handleRecommend(event);
                case "help" -> handleHelp(event);
                default -> event.reply("Unknown command").queue();
            }
        } catch (Exception e) {
            LOG.error("Command error: {}", e.getMessage(), e);
            event.reply("Error: " + e.getMessage()).queue();
        }
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (event.getAuthor().isBot()) return;
        if (!isAuthorized(event.getAuthor().getId())) return;
        if (jda != null && !event.getMessage().getMentions().isMentioned(jda.getSelfUser())) return;

        String message = event.getMessage().getContentStripped().toLowerCase();
        String reply = handleConversation(message);
        event.getChannel().sendMessage(reply).queue();
    }

    private String handleConversation(String message) {
        if (message.contains("what are you doing") || message.contains("current activity"))
            return formatCurrentActivity();
        if (message.contains("why did you stop") || message.contains("why stopped"))
            return "Last decision: " + brain.lastDecisionReason();
        if (message.contains("where should i") && message.contains("fish"))
            return formatBestFishing();
        if (message.contains("where should i") && message.contains("mine"))
            return formatBestMining();
        if (message.contains("best gemstone") || message.contains("what gemstone"))
            return formatBestMining();
        if (message.contains("how much money") || message.contains("how much coin"))
            return "Total inventory value: " + String.format("%.0f coins", inventory.totalValue());
        if (message.contains("why") && message.contains("location"))
            return "Current strategy reasoning: " + brain.lastDecisionReason();
        if (message.contains("mistake") || message.contains("error"))
            return formatRecentErrors();
        if (message.contains("should i switch") || message.contains("should i change"))
            return formatRecommendation();
        return "I'm currently " + brain.state() + ". Confidence: " + String.format("%.0f%%", brain.confidence() * 100)
                + ". Ask me about mining, fishing, farming, or my current strategy.";
    }

    private void handleStatus(SlashCommandInteractionEvent event) {
        Strategy s = brain.activeStrategy();
        EmbedBuilder eb = new EmbedBuilder()
                .setTitle("SkyBlock AI Status")
                .setColor(brain.state() == AiBrain.State.RUNNING ? Color.GREEN : Color.ORANGE)
                .addField("State", brain.state().name(), true)
                .addField("Phase", brain.phase().name(), true)
                .addField("Objective", brain.objective().description(), true)
                .addField("Confidence", String.format("%.0f%%", brain.confidence() * 100), true)
                .addField("Strategy", s != null ? s.name() : "None", true)
                .addField("Est. Coins/Hr", s != null ? String.format("%.0f", s.estimatedCoinsPerHour()) : "N/A", true)
                .setTimestamp(Instant.now());
        event.replyEmbeds(eb.build()).queue();
    }

    private void handleInventory(SlashCommandInteractionEvent event) {
        EmbedBuilder eb = new EmbedBuilder()
                .setTitle("Inventory")
                .setColor(inventory.isFull() ? Color.RED : Color.BLUE)
                .addField("Slots Used", inventory.filledSlots() + "/36", true)
                .addField("Total Value", String.format("%.0f coins", inventory.totalValue()), true);
        inventory.itemCounts().forEach((name, count) -> eb.addField(name, String.valueOf(count), true));
        event.replyEmbeds(eb.build()).queue();
    }

    private void handleStats(SlashCommandInteractionEvent event) {
        EmbedBuilder eb = new EmbedBuilder()
                .setTitle("Statistics")
                .setColor(Color.CYAN)
                .addField("Total Decisions", String.valueOf(memory.totalDecisions()), true)
                .addField("Strategy Outcomes", String.valueOf(memory.totalOutcomes()), true)
                .addField("Known Items", String.valueOf(knowledge.totalItems()), true);
        event.replyEmbeds(eb.build()).queue();
    }

    private void handleLocation(SlashCommandInteractionEvent event) {
        RecognitionResult r = latestResult.get();
        String loc = r != null && r.location() != null ? r.location().area() : "Unknown";
        event.reply("Current location: **" + loc + "**").queue();
    }

    private void handleStrategy(SlashCommandInteractionEvent event) {
        Strategy s = brain.activeStrategy();
        if (s == null) { event.reply("No active strategy").queue(); return; }
        EmbedBuilder eb = new EmbedBuilder()
                .setTitle("Current Strategy: " + s.name())
                .setDescription(s.reasoning())
                .addField("Activity", s.activity().name(), true)
                .addField("Location", s.location(), true)
                .addField("Est. Coins/Hr", String.format("%.0f", s.estimatedCoinsPerHour()), true)
                .addField("Confidence", String.format("%.0f%%", s.confidence() * 100), true)
                .setColor(Color.GREEN);
        event.replyEmbeds(eb.build()).queue();
    }

    private void handleBestMining(SlashCommandInteractionEvent event) { event.reply(formatBestMining()).queue(); }
    private void handleBestFishing(SlashCommandInteractionEvent event) { event.reply(formatBestFishing()).queue(); }
    private void handleBestFarming(SlashCommandInteractionEvent event) { event.reply(formatBestFarming()).queue(); }

    private void handleBestProfit(SlashCommandInteractionEvent event) {
        var strats = strategyManager.evaluate(Objective.MAX_COINS_PER_HOUR, GameSituation.unknown());
        StringBuilder sb = new StringBuilder("**Coins/Hr Comparison:**\n");
        strats.stream().limit(10).forEach(s ->
                sb.append(String.format("- **%s** (%s): ~%.0f coins/hr\n", s.name(), s.activity(), s.estimatedCoinsPerHour())));
        event.reply(sb.toString()).queue();
    }

    private void handleMarket(SlashCommandInteractionEvent event) {
        StringBuilder sb = new StringBuilder("**Market Prices:**\n");
        market.allPrices().entrySet().stream().limit(15).forEach(e -> {
            var d = e.getValue();
            sb.append(String.format("- **%s**: Buy %.1f / Sell %.1f\n", e.getKey(), d.buyPrice(), d.sellPrice()));
        });
        event.reply(sb.toString()).queue();
    }

    private void handleRecommend(SlashCommandInteractionEvent event) { event.reply(formatRecommendation()).queue(); }

    private void handleHelp(SlashCommandInteractionEvent event) {
        event.reply("""
                **SkyBlock AI Commands:**
                `/status` - Current AI status
                `/start` `/pause` `/resume` `/stop` - Control AI
                `/mining` `/fishing` `/farming` - Switch activity
                `/inventory` - View inventory
                `/stats` - View statistics
                `/location` - Current location
                `/strategy` - Current strategy info
                `/best_mining` `/best_fishing` `/best_farming` - Best recommendations
                `/best_profit` - Compare coins/hr
                `/market` - Market prices
                `/recommend` - AI recommendation
                You can also ask me questions naturally!
                """).queue();
    }

    private String formatCurrentActivity() {
        Strategy s = brain.activeStrategy();
        if (s == null) return "I'm idle. No strategy selected.";
        return String.format("I'm %s using strategy '%s'. %s. Confidence: %.0f%%",
                brain.state(), s.name(), s.reasoning(), brain.confidence() * 100);
    }

    private String formatBestMining() {
        Strategy s = strategyManager.recommend(Objective.MINING_PROGRESSION, GameSituation.unknown());
        return String.format("Best mining: **%s** at %s (~%.0f coins/hr)", s.name(), s.location(), s.estimatedCoinsPerHour());
    }

    private String formatBestFishing() {
        var strats = strategyManager.evaluate(Objective.FISHING_PROGRESSION, GameSituation.unknown());
        var fish = strats.stream().filter(s -> s.activity() == com.sbvision.recognition.Activity.FISHING).findFirst();
        return fish.map(s -> String.format("Best fishing: **%s** at %s (~%.0f coins/hr)",
                s.name(), s.location(), s.estimatedCoinsPerHour())).orElse("No fishing data available.");
    }

    private String formatBestFarming() {
        var strats = strategyManager.evaluate(Objective.FARMING_PROGRESSION, GameSituation.unknown());
        var farm = strats.stream().filter(s -> s.activity() == com.sbvision.recognition.Activity.FARMING).findFirst();
        return farm.map(s -> String.format("Best farming: **%s** (~%.0f coins/hr)",
                s.name(), s.estimatedCoinsPerHour())).orElse("No farming data available.");
    }

    private String formatRecentErrors() {
        var decisions = memory.recentDecisions(5);
        if (decisions.isEmpty()) return "No recent decisions recorded.";
        StringBuilder sb = new StringBuilder("Recent decisions:\n");
        decisions.forEach(d -> sb.append(String.format("- [%s] %s: %s\n",
                d.activity(), d.strategyName(), d.reason())));
        return sb.toString();
    }

    private String formatRecommendation() {
        Strategy s = strategyManager.recommend(brain.objective(), GameSituation.unknown());
        Strategy current = brain.activeStrategy();
        if (current != null && current.name().equals(s.name())) {
            return "You're already on the best strategy: **" + s.name() + "** (" + s.reasoning() + ")";
        }
        return String.format("I recommend switching to **%s**: %s (~%.0f coins/hr vs current)",
                s.name(), s.reasoning(), s.estimatedCoinsPerHour());
    }

    @Override
    public void close() {
        if (jda != null) { jda.shutdown(); jda = null; }
    }
}
