package com.sbvision;

import com.sbvision.vision.text.GlyphBank;
import com.sbvision.vision.text.PixelTextReader;
import com.sbvision.world.LocationReader;
import com.sbvision.world.WorldCatalog;

import com.sbvision.activities.combat.CombatRecognizer;
import com.sbvision.activities.farming.FarmingRecognizer;
import com.sbvision.activities.fishing.FishingRecognizer;
import com.sbvision.activities.mining.MiningRecognizer;
import com.sbvision.analytics.ActivityStatistics;
import com.sbvision.analytics.SystemMonitor;
import com.sbvision.brain.AiBrain;
import com.sbvision.capture.CaptureException;
import com.sbvision.capture.CapturePipeline;
import com.sbvision.capture.FrameSources;
import com.sbvision.config.AppConfig;
import com.sbvision.config.ConfigLoader;
import com.sbvision.database.AsyncRecognitionRecorder;
import com.sbvision.database.Database;
import com.sbvision.database.DatasetRepository;
import com.sbvision.database.ModelRepository;
import com.sbvision.database.RecognitionRepository;
import com.sbvision.intelligence.FarmingIntelligence;
import com.sbvision.intelligence.FishingIntelligence;
import com.sbvision.intelligence.MiningIntelligence;
import com.sbvision.inventory.InventoryTracker;
import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.learning.LearningEngine;
import com.sbvision.market.MarketIntelligence;
import com.sbvision.memory.MemoryStore;
import com.sbvision.navigation.Navigator;
import com.sbvision.models.ModelDescriptor;
import com.sbvision.models.ModelManager;
import com.sbvision.models.ModelStatus;
import com.sbvision.models.dataset.DatasetManager;
import com.sbvision.models.eval.EvaluationService;
import com.sbvision.recognition.ActivityRecognizer;
import com.sbvision.recognition.RecognitionEngine;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.strategy.StrategyManager;
import com.sbvision.vision.ColorProfiles;
import com.sbvision.vision.OpenCvLoader;
import com.sbvision.vision.TemplateMatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Composition root: builds and owns every subsystem. Shared by the JavaFX UI and the headless CLI.
 */
public final class AppContext implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AppContext.class);

    private final ConfigLoader configLoader;
    private final AppConfig config;
    private final Database database;
    private final RecognitionRepository recognitionRepo;
    private final DatasetRepository datasetRepo;
    private final ModelRepository modelRepo;
    private final ModelManager modelManager;
    private final TemplateMatcher templates;
    private final RecognitionEngine engine;
    private final ActivityStatistics statistics = new ActivityStatistics(200);
    private final AsyncRecognitionRecorder recorder;
    private final WorldCatalog worldCatalog;
    private final GlyphBank glyphBank;
    private final Path glyphBankPath;
    private final DatasetManager dataset;
    private final EvaluationService evaluation;
    private final SystemMonitor systemMonitor = new SystemMonitor();
    private final KnowledgeBase knowledgeBase;
    private final MarketIntelligence marketIntelligence;
    private final MemoryStore memoryStore;
    private final InventoryTracker inventoryTracker;
    private final StrategyManager strategyManager;
    private final AiBrain aiBrain;
    private final Navigator navigator;
    private final LearningEngine learningEngine;
    private final MiningIntelligence miningIntelligence;
    private final FishingIntelligence fishingIntelligence;
    private final FarmingIntelligence farmingIntelligence;
    private final AtomicReference<RecognitionResult> latest = new AtomicReference<>();
    private final AtomicReference<String> captureStatus = new AtomicReference<>("Stopped");
    private CapturePipeline pipeline;

    public AppContext(ConfigLoader loader, boolean persistent) {
        OpenCvLoader.ensureLoaded();
        this.configLoader = loader;
        this.config = loader.load();
        this.database = persistent ? Database.open(Path.of(config.storage.databasePath)) : Database.inMemory();
        this.recognitionRepo = new RecognitionRepository(database);
        this.datasetRepo = new DatasetRepository(database);
        this.modelRepo = new ModelRepository(database);
        this.modelManager = new ModelManager(config.model);
        this.templates = TemplateMatcher.load(Path.of(config.processing.templatesDir), config.processing.templateThreshold);

        ColorProfiles colors = new ColorProfiles(config);
        List<ActivityRecognizer> recognizers = allRecognizers(colors).stream()
                .filter(r -> isEnabled(config, r.activity())).toList();
        LOG.info("Enabled activities: {}", recognizers.stream().map(ActivityRecognizer::activity).toList());
        this.engine = new RecognitionEngine(config, modelManager::detector, templates, recognizers);
        engine.setClassifier(modelManager::classifier);
        this.glyphBankPath = Path.of(config.location.glyphBank);
        this.worldCatalog = loadCatalog(Path.of(config.location.catalog));
        GlyphBank bank;
        try {
            bank = GlyphBank.load(glyphBankPath);
        } catch (java.io.IOException e) {
            LOG.warn("Could not read glyph bank {}: {}", glyphBankPath, e.toString());
            bank = GlyphBank.empty();
        }
        this.glyphBank = bank;
        if (config.location.enabled) {
            engine.setLocationReader(new LocationReader(new PixelTextReader(bank), worldCatalog, config.location));
            LOG.info("Location reading on: {} known areas, {} font glyphs ({} characters)",
                    worldCatalog.size(), bank.size(), bank.characterCount());
        }
        this.recorder = new AsyncRecognitionRecorder(recognitionRepo, statistics, config.storage.persistEveryNFrames);
        engine.addListener(recorder);
        engine.addListener(latest::set);

        this.dataset = new DatasetManager(datasetRepo, Path.of(config.storage.datasetDir));
        this.evaluation = new EvaluationService(dataset, modelRepo, config);

        this.knowledgeBase = KnowledgeBase.load(Path.of("data/knowledge"));
        this.marketIntelligence = new MarketIntelligence(config.market.hypixelApiKey);
        this.memoryStore = new MemoryStore(database);
        this.inventoryTracker = new InventoryTracker(marketIntelligence);
        this.strategyManager = new StrategyManager(knowledgeBase, marketIntelligence, memoryStore);
        this.aiBrain = new AiBrain(strategyManager, memoryStore);
        this.navigator = new Navigator(knowledgeBase);
        this.learningEngine = new LearningEngine(memoryStore);
        this.miningIntelligence = new MiningIntelligence(knowledgeBase, marketIntelligence);
        this.fishingIntelligence = new FishingIntelligence(knowledgeBase, marketIntelligence);
        this.farmingIntelligence = new FarmingIntelligence(knowledgeBase, marketIntelligence);
        engine.addListener(aiBrain::observe);
        engine.addListener(r -> {
            if (r.location() != null) navigator.updateLocation(r.location());
        });
        LOG.info("AI Brain initialized: {} items, {} mining resources, {} crops, {} fishing locations",
                knowledgeBase.totalItems(), knowledgeBase.miningResources().size(),
                knowledgeBase.farmingCrops().size(), knowledgeBase.fishingLocations().size());

        loadModel();
    }

    public static List<ActivityRecognizer> allRecognizers(ColorProfiles colors) {
        return List.of(new CombatRecognizer(colors), new FishingRecognizer(colors),
                new MiningRecognizer(colors), new FarmingRecognizer(colors));
    }

    public static boolean isEnabled(AppConfig cfg, com.sbvision.recognition.Activity a) {
        return cfg.enabledActivities == null || cfg.enabledActivities.isEmpty()
                || cfg.enabledActivities.stream().anyMatch(s -> s.equalsIgnoreCase(a.name()));
    }

    /** Registers all model files and loads the configured/newest one. */
    public ModelStatus loadModel() {
        for (ModelDescriptor d : modelManager.scan()) {
            try {
                modelRepo.register(d);
            } catch (RuntimeException e) {
                LOG.warn("Could not register model {}: {}", d.fileName(), e.getMessage());
            }
        }
        ModelStatus s = modelManager.loadDefault();
        if (s.state() == ModelStatus.State.READY) {
            modelRepo.versions().stream().filter(v -> v.fileName().equals(s.activeModel())).findFirst()
                    .ifPresent(v -> modelRepo.setActive(v.id()));
        }
        LOG.info("Model status: {} - {}", s.state(), s.message());
        return s;
    }

    /** Starts capture + recognition on the given source spec (or the configured one if null). */
    public synchronized void start(String sourceSpec) throws CaptureException {
        stop();
        String spec = sourceSpec != null ? sourceSpec : config.capture.source;
        var c = config.capture;
        pipeline = new CapturePipeline(FrameSources.fromSpec(spec), c.queueCapacity, c.targetFps, c.loopFiniteSources,
                c.maxReconnectAttempts, c.reconnectBackoffMillis);
        pipeline.setStatusListener(captureStatus::set);
        pipeline.start();
        engine.start(pipeline);
        captureStatus.set("Running: " + spec);
    }

    public synchronized void stop() {
        engine.stop();
        if (pipeline != null) {
            pipeline.close();
            pipeline = null;
            captureStatus.set("Stopped");
        }
    }

    public synchronized boolean isRunning() { return engine.isRunning(); }

    public AppConfig config() { return config; }
    public ConfigLoader configLoader() { return configLoader; }
    public Database database() { return database; }
    public RecognitionRepository recognitionRepository() { return recognitionRepo; }
    public ModelRepository modelRepository() { return modelRepo; }
    public ModelManager modelManager() { return modelManager; }
    public RecognitionEngine engine() { return engine; }
    public ActivityStatistics statistics() { return statistics; }
    public AsyncRecognitionRecorder recorder() { return recorder; }
    public DatasetManager dataset() { return dataset; }
    public EvaluationService evaluation() { return evaluation; }
    public SystemMonitor systemMonitor() { return systemMonitor; }
    public WorldCatalog worldCatalog() { return worldCatalog; }
    public GlyphBank glyphBank() { return glyphBank; }
    public KnowledgeBase knowledgeBase() { return knowledgeBase; }
    public MarketIntelligence marketIntelligence() { return marketIntelligence; }
    public MemoryStore memoryStore() { return memoryStore; }
    public InventoryTracker inventoryTracker() { return inventoryTracker; }
    public StrategyManager strategyManager() { return strategyManager; }
    public AiBrain aiBrain() { return aiBrain; }
    public Navigator navigator() { return navigator; }
    public LearningEngine learningEngine() { return learningEngine; }
    public MiningIntelligence miningIntelligence() { return miningIntelligence; }
    public FishingIntelligence fishingIntelligence() { return fishingIntelligence; }
    public FarmingIntelligence farmingIntelligence() { return farmingIntelligence; }

    /** Saves glyphs taught from the dashboard. */
    public void saveGlyphBank() throws java.io.IOException { glyphBank.save(glyphBankPath); }

    private static WorldCatalog loadCatalog(Path p) {
        try {
            WorldCatalog c = WorldCatalog.load(p);
            if (c.size() == 0) LOG.warn("No world catalog at {}; area names cannot be matched", p);
            return c;
        } catch (java.io.IOException e) {
            LOG.warn("Could not read world catalog {}: {}", p, e.toString());
            return WorldCatalog.empty();
        }
    }
    public RecognitionResult latestResult() { return latest.get(); }
    public String captureStatus() { return captureStatus.get(); }
    public synchronized CapturePipeline pipeline() { return pipeline; }

    @Override
    public void close() {
        stop();
        aiBrain.close();
        marketIntelligence.close();
        memoryStore.close();
        engine.close();
        recorder.close();
        modelManager.close();
        templates.close();
        database.close();
        LOG.info("Shutdown complete");
    }
}
