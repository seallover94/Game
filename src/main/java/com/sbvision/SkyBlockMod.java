package com.sbvision;

import com.sbvision.brain.AiBrain;
import com.sbvision.config.AppConfig;
import com.sbvision.config.ConfigLoader;
import com.sbvision.database.Database;
import com.sbvision.intelligence.FarmingIntelligence;
import com.sbvision.intelligence.FishingIntelligence;
import com.sbvision.intelligence.MiningIntelligence;
import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.learning.LearningEngine;
import com.sbvision.market.AuctionSniper;
import com.sbvision.market.MarketIntelligence;
import com.sbvision.memory.MemoryStore;
import com.sbvision.mod.ChatListener;
import com.sbvision.mod.ChatParser;
import com.sbvision.mod.GameStateReader;
import com.sbvision.mod.HudOverlay;
import com.sbvision.mod.ModCommands;
import com.sbvision.mod.ModNavigator;
import com.sbvision.mod.PlayerController;
import com.sbvision.strategy.StrategyManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

public class SkyBlockMod implements ClientModInitializer {
    public static final String MOD_ID = "skyblock-ai";
    private static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    private static SkyBlockMod instance;

    private Database db;
    private KnowledgeBase knowledge;
    private MarketIntelligence market;
    private MemoryStore memory;
    private StrategyManager strategyManager;
    private AiBrain brain;
    private LearningEngine learning;
    private MiningIntelligence mining;
    private FishingIntelligence fishing;
    private FarmingIntelligence farming;
    private GameStateReader gameState;
    private PlayerController playerController;
    private ModNavigator navigator;
    private HudOverlay hud;
    private ChatParser chatParser;
    private AuctionSniper auctionSniper;
    private AppConfig config;

    private KeyMapping dashboardKey;
    private KeyMapping toggleBrainKey;

    private int tickCounter;

    @Override
    public void onInitializeClient() {
        instance = this;
        LOG.info("SkyBlock AI initializing...");

        loadConfig();
        initSubsystems();
        registerKeybinds();
        registerEvents();
        ModCommands.register();
        ChatListener.register();

        LOG.info("SkyBlock AI ready — press {} to open dashboard, {} to toggle brain",
                "R", "B");
    }

    private void loadConfig() {
        Path configDir = Path.of("config", MOD_ID);
        configDir.toFile().mkdirs();
        config = ConfigLoader.load(configDir.resolve("config.json"));
    }

    private void initSubsystems() {
        Path dataDir = Path.of("config", MOD_ID, "data");
        dataDir.toFile().mkdirs();

        db = new Database(dataDir.resolve("skyblock-ai.db"));
        knowledge = new KnowledgeBase();
        market = new MarketIntelligence(config.market() != null ? config.market().apiKey() : "");
        memory = new MemoryStore(db);
        strategyManager = new StrategyManager(knowledge, market, memory);
        brain = new AiBrain(strategyManager, memory);
        learning = new LearningEngine(memory);
        mining = new MiningIntelligence(knowledge, market);
        fishing = new FishingIntelligence(knowledge, market);
        farming = new FarmingIntelligence(knowledge, market);
        gameState = new GameStateReader(knowledge);
        playerController = new PlayerController();
        navigator = new ModNavigator(knowledge);
        hud = new HudOverlay(this);
        chatParser = new ChatParser();
        auctionSniper = new AuctionSniper(market);

        if (config.market() != null && config.market().livePricing()) {
            market.startLiveFetching();
        }
    }

    private void registerKeybinds() {
        dashboardKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.skyblock-ai.dashboard",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_R,
                "category.skyblock-ai"
        ));
        toggleBrainKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.skyblock-ai.toggle_brain",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_B,
                "category.skyblock-ai"
        ));
    }

    private void registerEvents() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;

            // Handle keybinds
            while (dashboardKey.consumeClick()) {
                client.setScreen(new com.sbvision.gui.DashboardScreen());
            }
            while (toggleBrainKey.consumeClick()) {
                if (brain.state() == AiBrain.State.RUNNING) {
                    brain.stop();
                    sendChat("SkyBlock AI brain stopped.");
                } else {
                    brain.start();
                    sendChat("SkyBlock AI brain started.");
                }
            }

            // AI tick (every 20 ticks = 1 second)
            tickCounter++;
            if (tickCounter % 20 == 0) {
                gameState.update(client);
                brain.observe(gameState.currentSituation());

                if (navigator.isNavigating()) {
                    navigator.tick(client.player);
                }
            }
        });

        HudRenderCallback.EVENT.register((drawContext, renderTickCounter) -> {
            hud.render(drawContext, renderTickCounter);
        });
    }

    private void sendChat(String message) {
        var client = net.minecraft.client.Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendMessage(
                    net.minecraft.text.Component.literal("§b[SkyBlock AI]§r " + message), false);
        }
    }

    public void shutdown() {
        LOG.info("SkyBlock AI shutting down...");
        brain.close();
        auctionSniper.close();
        market.close();
        db.close();
    }

    public static SkyBlockMod getInstance() { return instance; }
    public AiBrain brain() { return brain; }
    public StrategyManager strategyManager() { return strategyManager; }
    public MarketIntelligence market() { return market; }
    public KnowledgeBase knowledge() { return knowledge; }
    public MemoryStore memory() { return memory; }
    public LearningEngine learning() { return learning; }
    public MiningIntelligence mining() { return mining; }
    public FishingIntelligence fishing() { return fishing; }
    public FarmingIntelligence farming() { return farming; }
    public GameStateReader gameState() { return gameState; }
    public PlayerController playerController() { return playerController; }
    public ModNavigator navigator() { return navigator; }
    public ChatParser chatParser() { return chatParser; }
    public AuctionSniper auctionSniper() { return auctionSniper; }
    public AppConfig config() { return config; }
}
