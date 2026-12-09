package com.sbvision.config;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Root application configuration. Mutable POJO so it can be (de)serialised by Jackson and
 * edited from the settings page. Every field has a sensible default.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppConfig {
    public Capture capture = new Capture();
    public Processing processing = new Processing();
    public Classifier classifier = new Classifier();
    public Model model = new Model();
    public Storage storage = new Storage();
    public Location location = new Location();
    public Discord discord = new Discord();
    public Brain brain = new Brain();
    public Market market = new Market();
    /** Activities to recognise (any of COMBAT, FISHING, MINING, FARMING). Disabled ones always score 0. */
    public List<String> enabledActivities = new ArrayList<>(List.of("COMBAT", "FISHING", "MINING", "FARMING"));
    /** Optional overrides of colour ranges used by the heuristic recognisers, keyed by range name. */
    public Map<String, ColorRangeConfig> colorOverrides = new LinkedHashMap<>();

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Capture {
        /** "screen", "screen:x,y,w,h", "folder:path", "image:path" or "video:path". */
        public String source = "screen";
        public double targetFps = 10.0;
        /** Bounded queue between capture and processing; oldest frames are dropped when full. */
        public int queueCapacity = 4;
        /** Loop finite sources (image folders / videos) for demo purposes. */
        public boolean loopFiniteSources = false;
        public int maxReconnectAttempts = 5;
        public long reconnectBackoffMillis = 1000;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Processing {
        /** Frames are resized to this width before analysis (aspect ratio preserved). */
        public int analysisWidth = 640;
        /** Number of worker threads used to run the activity recognisers in parallel. */
        public int workerThreads = 3;
        /** Frames slower than this are logged as warnings. */
        public long slowFrameMillis = 250;
        public boolean previewEnabled = true;
        public int previewWidth = 640;
        /** Directory with template images: templates/&lt;activity&gt;/&lt;label&gt;.png */
        public String templatesDir = "templates";
        public double templateThreshold = 0.80;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Classifier {
        /** Sliding window size (frames) used for temporal smoothing. */
        public int windowSize = 8;
        /** Minimum smoothed confidence for an activity to be reported. */
        public double minConfidence = 0.55;
        /** Required margin between the best and second-best activity, otherwise "ambiguous". */
        public double ambiguityMargin = 0.10;
        /** Consecutive frames a new activity must win before the state switches. */
        public int switchFrames = 3;
        /** All activity scores below this and little motion =&gt; IDLE. */
        public double idleThreshold = 0.25;
        public double idleMotionThreshold = 0.01;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Model {
        public String modelsDir = "models";
        /** File name of the ONNX model to activate on start (null = newest registered). */
        public String activeModel;
        public double confidenceThreshold = 0.35;
        public double nmsIouThreshold = 0.45;
        public int intraOpThreads = 2;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    /** Reading the area (scoreboard) and coordinates (F3 screen) from the HUD text. */
    public static class Location {
        public boolean enabled = true;
        /** Read the HUD text on every Nth frame; it changes slowly and OCR runs at full resolution. */
        public int everyNFrames = 3;
        public String glyphBank = "font/glyphs.json";
        public String catalog = "config/world/locations.json";
        /** Scoreboard sidebar search region as fractions of the frame: x, y, width, height. */
        public List<Double> scoreboardRegion = new ArrayList<>(List.of(0.68, 0.08, 0.32, 0.80));
        /** F3 debug text search region (top-left). */
        public List<Double> debugRegion = new ArrayList<>(List.of(0.0, 0.0, 0.55, 0.65));
        /** Minimum similarity (0..1) between a scoreboard line and a known area name. */
        public double minAreaSimilarity = 0.75;
        /** Consecutive matching readings before the current area changes. */
        public int confirmReadings = 2;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Discord {
        public boolean enabled = false;
        public String botToken = "";
        public String webhookUrl = "";
        public List<String> authorizedUserIds = new ArrayList<>();
        public int rateLimitPerMinute = 30;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Brain {
        public boolean enabled = true;
        public double switchThreshold = 1.15;
        public int tickIntervalSeconds = 1;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Market {
        public String hypixelApiKey = "";
        public int refreshIntervalMinutes = 5;
    }

    public static class Storage {
        public String databasePath = "data/skyblock-vision.db";
        public String datasetDir = "dataset";
        /** Persist one recognition row every N processed frames (state changes are always stored). */
        public int persistEveryNFrames = 10;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ColorRangeConfig {
        public int hLow, sLow, vLow, hHigh = 180, sHigh = 255, vHigh = 255;
        public ColorRangeConfig() {}
        public ColorRangeConfig(int hLow, int sLow, int vLow, int hHigh, int sHigh, int vHigh) {
            this.hLow = hLow; this.sLow = sLow; this.vLow = vLow;
            this.hHigh = hHigh; this.sHigh = sHigh; this.vHigh = vHigh;
        }
    }

    /** Validates values and clamps the ones that would break the pipeline. Returns warnings. */
    public List<String> validate() {
        List<String> warnings = new ArrayList<>();
        if (capture.targetFps <= 0 || capture.targetFps > 60) {
            warnings.add("capture.targetFps out of range (0,60], using 10");
            capture.targetFps = 10;
        }
        if (capture.queueCapacity < 1) { warnings.add("capture.queueCapacity < 1, using 1"); capture.queueCapacity = 1; }
        if (processing.analysisWidth < 160 || processing.analysisWidth > 3840) {
            warnings.add("processing.analysisWidth out of range [160,3840], using 640");
            processing.analysisWidth = 640;
        }
        if (processing.workerThreads < 1) { warnings.add("processing.workerThreads < 1, using 1"); processing.workerThreads = 1; }
        if (classifier.windowSize < 1) { warnings.add("classifier.windowSize < 1, using 1"); classifier.windowSize = 1; }
        if (classifier.switchFrames < 1) classifier.switchFrames = 1;
        classifier.minConfidence = clamp01(classifier.minConfidence);
        classifier.idleThreshold = clamp01(classifier.idleThreshold);
        model.confidenceThreshold = clamp01(model.confidenceThreshold);
        model.nmsIouThreshold = clamp01(model.nmsIouThreshold);
        if (storage.persistEveryNFrames < 1) storage.persistEveryNFrames = 1;
        return warnings;
    }

    private static double clamp01(double v) { return Math.max(0, Math.min(1, v)); }
}
