# SkyBlock AI

[![Java 21](https://img.shields.io/badge/Java-21-blue?logo=openjdk)](https://openjdk.org/)
[![Maven](https://img.shields.io/badge/Maven-3.8+-C71A36?logo=apachemaven)](https://maven.apache.org/)
[![Tests](https://img.shields.io/badge/tests-194-green)]()
[![License](https://img.shields.io/badge/license-MIT-blue)]()

An autonomous AI system for Hypixel SkyBlock built in Java 21. Combines computer vision, real-time decision-making, market intelligence, game knowledge, persistent memory, and a Discord bot into a modular desktop application with a JavaFX dashboard.

> **Important:** This project is designed for use in **authorized test environments only**. It does not implement anti-cheat evasion. Users are responsible for complying with Hypixel's Terms of Service.

---

## Table of Contents

- [Features](#features)
- [Architecture](#architecture)
- [Prerequisites](#prerequisites)
- [Installation](#installation)
- [Configuration](#configuration)
- [Usage](#usage)
- [Dashboard](#dashboard)
- [Discord Bot](#discord-bot)
- [Project Structure](#project-structure)
- [Development](#development)
- [Testing](#testing)
- [Important Notice](#important-notice)
- [License](#license)

---

## Features

### Computer Vision

| Capability | Description |
|---|---|
| Screen Capture | Live screen, image folder, and video file sources with bounded frame queue and automatic reconnection |
| Object Detection | ONNX Runtime with YOLOv8/v11 and v5 model support, hot-swapping, SHA-256 versioning |
| Scene Classification | YOLOv8-cls ONNX classifier blended into activity scores at configurable weight |
| Activity Recognition | Combat, fishing, mining, farming detection using HSV color analysis, motion tracking, and temporal smoothing |
| HUD Analysis | Scoreboard, chat, title, and action bar region analysis with text density measurement |
| OCR Text Reading | Tesseract OCR (Tess4J) integration plus pixel-exact Minecraft font reader with teachable glyph bank |
| Location Tracking | Reads scoreboard area names and F3 coordinates, matched against 310 wiki locations |
| Text Line Detection | Floating text detection (nametags, damage numbers) with health-color and crit-gold classification |
| Template Matching | OpenCV template matching with configurable threshold for known visual patterns |

### AI Brain

The central decision engine runs a continuous autonomous cycle:

```
OBSERVE --> UNDERSTAND --> ANALYZE --> PLAN --> ACT --> EVALUATE --> LEARN
```

- Configurable objectives: Max Coins/Hour, Max XP/Hour, Mining/Fishing/Farming Progression, Specific Resource, Balanced
- Strategy evaluation based on market data, game knowledge, and historical performance from memory
- Automatic activity switching when a better strategy exceeds the current one by a configurable threshold
- State management (IDLE, RUNNING, PAUSED, ERROR) with listener notifications

### Mining Intelligence

- **Locations:** Dwarven Mines (mithril, titanium), Crystal Hollows (ruby, jade, amber, sapphire, amethyst, topaz, hard stone), Glacite Tunnels (glacite)
- Commission tracking with completion counters
- Thread-safe collection tracking per resource type
- Ore and gemstone recommendations based on market prices, collection rates, and XP yield
- Session performance metrics: coins earned, XP gained, coins-per-hour

### Fishing Intelligence

- **Rod tiers:** Starter Rod through Rod of the Sea, each with speed multipliers
- **Bait types:** Fish, Light, Dark, Spiked, Whale, Blessed -- with speed and rare-catch bonuses
- Sea creature and trophy fish tracking
- Location-based recommendations using fishing location knowledge
- Catch rate analysis and session performance tracking

### Farming Intelligence

- **Garden progression:** Seed, Sprouting, Growing, Mature, Harvestable growth stages
- Farming Fortune calculations with base + equipment modifiers
- Contest participation and medal tracking
- Crop recommendations by profitability: wheat, carrot, potato, sugar cane, nether wart, pumpkin, melon, cactus, cocoa beans, mushroom
- Garden milestone tracking per crop

### Market Intelligence

- Bazaar price tracking with buy/sell prices and volume data
- Estimated fallback prices for 20 tracked resources when API is unavailable
- Hypixel API integration for live market data (optional, requires API key)
- Price history with snapshot archive (up to 1000 entries)
- Profit-per-hour estimation for each activity and resource

### Knowledge Database

- **Items:** 20+ SkyBlock items with base value, XP per unit, collection rates, locations, and requirements
- **Fishing locations:** 5 locations with sea creature tables and loot data
- **Game locations:** 6+ structured locations with associated activities and resources
- **Equipment:** Gear information with stat modifiers
- Expandable via JSON files in `data/knowledge/`
- Runtime-loadable: add items without recompiling

### Learning Engine

- Compares predicted vs actual coins-per-hour for each strategy
- Tracks performance records per strategy with rolling averages
- Confidence adjustments (0.5x to 1.5x) based on historical accuracy
- Identifies inefficiencies when actual performance consistently underperforms predictions
- Learning events logged with timestamps, predictions, actuals, and assessments

### Discord Bot

18 slash commands for remote monitoring and control:

| Command | Description |
|---|---|
| `/status` | View current AI state, activity, strategy, and confidence |
| `/start` | Start the AI brain |
| `/pause` | Pause the AI brain |
| `/resume` | Resume from pause |
| `/stop` | Stop the AI safely |
| `/mining` | Select mining activity |
| `/fishing` | Select fishing activity |
| `/farming` | Select farming activity |
| `/inventory` | View tracked inventory |
| `/stats` | View session statistics |
| `/location` | View current in-game location |
| `/strategy` | View current strategy and alternatives |
| `/best_mining` | Get best mining recommendation |
| `/best_fishing` | Get best fishing recommendation |
| `/best_farming` | Get best farming recommendation |
| `/best_profit` | Compare coins-per-hour across activities |
| `/market` | View current market prices |
| `/recommend` | Get AI recommendation for current situation |
| `/help` | List available commands |

Additional features:
- Natural language conversation via `MessageReceivedEvent` handling
- Webhook notifications for strategy switches, performance milestones, and alerts
- Authorized user whitelist (optional, all users allowed when list is empty)
- Rate limiting (configurable per minute)

### JavaFX Dashboard

7 pages for real-time monitoring and control:

| Page | Contents |
|---|---|
| **Dashboard** | Live annotated preview, detected activity and confidence, per-frame scores, recognized objects, FPS, latency avg/p95, CPU, heap, model status, recognition history and events |
| **Activity** | Per-frame vs smoothed score chart, feature breakdown, objects and events for each enabled activity (Combat, Fishing, Mining, Farming) |
| **Analytics** | Time per activity (session and all-time), event counts, recent sessions, stored model evaluations |
| **World** | Current area, island and coordinates; wiki data for the current area; visited areas with events; X/Z event map; glyph teaching panel |
| **Brain** | AI Brain state, current phase, active strategy, objective, recent decisions, confidence metrics |
| **Dataset** | Capture frames with labels, import folders, stratified train/val split, YOLO export, evaluate models, rescan and reload, model version list |
| **Settings** | Capture source, processing, classifier thresholds (live-apply), model, location, Discord, brain, and market settings |

### Action Execution

- AWT Robot integration for mouse clicks, right-clicks, key presses, and key holds
- Explicitly gated behind an `enabled` flag (disabled by default)
- Asynchronous execution on a dedicated thread
- Designed exclusively for authorized test environments

### Navigation

- Environment-aware position tracking with stuck detection
- Navigation targets with route planning based on game knowledge
- 30-second stuck threshold with automatic recovery
- Location change detection and history tracking

### Persistent Memory

SQLite-backed storage for long-term learning:
- **Decisions:** timestamp, strategy, activity, reason, confidence, estimated coins-per-hour
- **Strategy outcomes:** strategy name, duration, coins collected, XP gained, actual coins-per-hour
- **Learned rates:** per-strategy average coins-per-hour with sample counts
- Bridges short-term in-memory deques with long-term database storage

---

## Architecture

```
com.sbvision/
  |
  +-- Launcher / AppContext          Entry point and composition root
  |
  +-- capture/                       Frame acquisition
  |     FrameSource, CapturePipeline (bounded queue, reconnect),
  |     ScreenCaptureSource, ImageFolderSource, VideoFileSource
  |
  +-- vision/                        Low-level image processing
  |     ColorAnalyzer, ColorProfiles, MotionTracker, HudAnalyzer,
  |     TemplateMatcher, ImagePreprocessor, TextLineDetector
  |     +-- text/                    PixelTextReader, GlyphBank
  |
  +-- recognition/                   Activity classification
  |     RecognitionEngine, TemporalActivityClassifier, ConfidenceScorer,
  |     FrameAnalysis, VisionEvent, RecognitionResult
  |
  +-- activities/                    Per-activity recognizers
  |     combat/, fishing/, mining/, farming/ + shared base
  |
  +-- brain/                         Autonomous decision engine
  |     AiBrain (OBSERVE->LEARN cycle), GameSituation, BrainListener
  |
  +-- strategy/                      Strategy evaluation
  |     StrategyManager, Strategy, Objective
  |
  +-- intelligence/                  Domain-specific intelligence
  |     MiningIntelligence, FishingIntelligence, FarmingIntelligence
  |
  +-- market/                        Market analysis
  |     MarketIntelligence, MarketData
  |
  +-- knowledge/                     Game knowledge base
  |     KnowledgeBase, SkyBlockItem, SkyBlockLocation,
  |     FishingLocationInfo, EquipmentInfo
  |
  +-- learning/                      Performance learning
  |     LearningEngine
  |
  +-- memory/                        Persistent decision memory
  |     MemoryStore, Decision, StrategyOutcome
  |
  +-- navigation/                    Position and route awareness
  |     Navigator, NavigationState, NavigationTarget
  |
  +-- action/                        Input execution (test envs only)
  |     ActionExecutor, GameAction
  |
  +-- inventory/                     Inventory state tracking
  |     InventoryTracker, InventoryItem
  |
  +-- models/                        ML model management
  |     OnnxYoloDetector, OnnxSceneClassifier, ModelManager,
  |     YoloDecoder, LabelTaxonomy, Detection
  |     +-- dataset/                 DatasetManager
  |     +-- eval/                    ActivityEvaluator, DetectionEvaluator
  |
  +-- discord/                       Discord integration
  |     DiscordBot, WebhookNotifier, DiscordConfig
  |
  +-- database/                      SQLite persistence
  |     Database, RecognitionRepository, DatasetRepository,
  |     ModelRepository, AsyncRecognitionRecorder
  |
  +-- world/                         Location tracking
  |     WorldCatalog (310 wiki areas), LocationReader, LocationTracker
  |
  +-- analytics/                     Performance metrics
  |     PerformanceTracker, SystemMonitor, ActivityStatistics
  |
  +-- ui/                            JavaFX application
  |     VisionApp, Page, Fx, UiSnapshot
  |     +-- pages/                   Dashboard, Activity, Analytics, World,
  |                                  Brain, Dataset, Settings pages
  |
  +-- config/                        Configuration
  |     AppConfig, ConfigLoader
  |
  +-- logging/                       Log management
  |     LogSetup, RateLimitedLogger
  |
  +-- tools/                         CLI utilities
        SyntheticSceneGenerator, TextTools
```

---

## Prerequisites

- **Java 21** or newer (JDK, not JRE)
- **Maven 3.8+**
- **Platform:** Windows, macOS, or Linux on x86-64 or arm64
- OpenCV, ONNX Runtime, JavaFX, and SQLite native libraries come from Maven
- For live capture: Minecraft in windowed or borderless mode on the same machine
- Optional: Python 3.9+ with `pip install ultralytics` for model training

---

## Installation

```bash
git clone <repository-url>
cd Game
mvn clean package       # Compile, run 194 tests, build fat jar
```

The fat jar (`target/skyblock-vision-1.0.0-all.jar`, ~230 MB) bundles all native libraries for every supported platform. On first start the app creates `config/config.json`, `data/skyblock-vision.db`, and `logs/`.

---

## Configuration

Configuration lives in `config/config.json`. Invalid values are clamped and logged; an unreadable file falls back to defaults.

### Configuration Reference

| Section | Key Fields | Purpose |
|---|---|---|
| `capture` | `source`, `targetFps`, `queueCapacity`, `loopFiniteSources`, `maxReconnectAttempts`, `reconnectBackoffMillis` | Frame source and bounded queue behavior |
| `processing` | `analysisWidth`, `workerThreads`, `slowFrameMillis`, `previewEnabled`, `previewWidth`, `templatesDir`, `templateThreshold` | Resolution, parallelism, template matching |
| `classifier` | `windowSize`, `minConfidence`, `ambiguityMargin`, `switchFrames`, `idleThreshold`, `idleMotionThreshold` | Temporal classification decision rule |
| `model` | `modelsDir`, `activeModel`, `confidenceThreshold`, `nmsIouThreshold`, `intraOpThreads` | ONNX detector settings |
| `storage` | `databasePath`, `datasetDir`, `persistEveryNFrames` | SQLite and dataset locations |
| `location` | `enabled`, `everyNFrames`, `glyphBank`, `catalog`, `minAreaSimilarity`, `confirmReadings` | HUD text reading and area matching |
| `discord` | `enabled`, `botToken`, `webhookUrl`, `authorizedUserIds`, `rateLimitPerMinute` | Discord bot and webhook |
| `brain` | `enabled`, `switchThreshold`, `tickIntervalSeconds` | AI brain behavior |
| `market` | `hypixelApiKey`, `refreshIntervalMinutes` | Hypixel API for live prices |
| `enabledActivities` | Array of `COMBAT`, `FISHING`, `MINING`, `FARMING` | Which recognizers run (empty = all) |
| `colorOverrides` | HSV ranges per color name | Retune color detection without recompiling |

### Discord Setup

1. Create a bot at the [Discord Developer Portal](https://discord.com/developers/applications)
2. Enable `GUILD_MESSAGES` and `MESSAGE_CONTENT` gateway intents
3. Set in `config/config.json`:
   ```json
   "discord": {
     "enabled": true,
     "botToken": "your-bot-token",
     "webhookUrl": "https://discord.com/api/webhooks/...",
     "authorizedUserIds": ["123456789"],
     "rateLimitPerMinute": 30
   }
   ```
4. Leave `authorizedUserIds` empty to allow all users

### Hypixel API (Optional)

For live bazaar market data, obtain an API key from Hypixel and set:
```json
"market": {
  "hypixelApiKey": "your-api-key",
  "refreshIntervalMinutes": 5
}
```
When no API key is configured, the system uses built-in estimated prices.

---

## Usage

### Running the Application

```bash
# Start the JavaFX dashboard
java -jar target/skyblock-vision-1.0.0-all.jar

# Or run from sources
mvn javafx:run
```

### Command Line Options

```
(no arguments)                           Start the JavaFX dashboard
[--source <spec>] [--autostart]          Dashboard with preset source, optionally auto-started
--headless --source <spec> [--frames N] [--no-db]
                                         Replay a source and print per-frame recognition
--evaluate <dir>                         Confusion matrix on <dir>/{combat,fishing,...}/*.png
--generate-samples <dir> [--count N]     Generate synthetic test scenes
--import <dir> [--classes a,b,c]         Import labelled screenshots into the dataset
--resplit                                Stratified train/val re-split of the dataset
--export-yolo <dir>                      Export annotations in YOLO format
--evaluate-dataset                       Evaluate on validation split
--read-text <image> [--region x,y,w,h]   Print HUD text lines from a screenshot
--learn-glyphs <labels.json>             Teach the font reader from labelled screenshots
--page <name>                            Open dashboard on a specific page
--config <file>                          Use a different config file
--verbose                                Enable debug logging
```

**Source specifications:** `screen`, `screen:x,y,w,h`, `folder:<dir>`, `image:<file>`, `video:<file.mp4|avi>`

### Try Without Minecraft

```bash
JAR=target/skyblock-vision-1.0.0-all.jar

# Generate synthetic test scenes
java -jar $JAR --generate-samples samples --count 12

# Evaluate activity recognition
java -jar $JAR --evaluate samples

# Headless per-frame output
java -jar $JAR --headless --source folder:samples/fishing

# Dashboard replaying a folder
java -jar $JAR --source folder:samples/mining --autostart
```

---

## Dashboard

The dashboard runs at 8 Hz poll rate, decoupled from the recognition engine speed. Database writes are sampled, batched, and asynchronous.

For live capture, set the source to `screen:x,y,w,h` covering the Minecraft window. Use the default GUI scale (Auto/3) so HUD regions line up.

---

## Discord Bot

The bot sets its Discord activity to "Playing Hypixel SkyBlock" and registers 18 slash commands on startup. All commands respond with rich embeds. Natural language messages are handled via conversation when the bot is mentioned or messaged directly.

Webhook notifications are sent for significant events (strategy switches, performance updates) via `WebhookNotifier`, independent of the slash command bot.

---

## Project Structure

```
Game/
+-- src/
|   +-- main/java/com/sbvision/     110+ Java source files (see Architecture above)
|   +-- test/java/com/sbvision/     24 test classes, 194 test methods
|
+-- config/
|   +-- config.json                  Application configuration
|   +-- world/locations.json         310 SkyBlock wiki locations (CC BY-SA 3.0)
|
+-- data/
|   +-- knowledge/                   Expandable JSON knowledge files
|   +-- skyblock-vision.db           SQLite database (created at runtime)
|
+-- models/                          ONNX model files (drop in and reload)
+-- font/
|   +-- glyphs.json                  Learned Minecraft font characters
|   +-- labels/                      Labelled screenshots for font training
|
+-- templates/                       Template images for matching
+-- dataset/                         Captured and imported training data
+-- scripts/
|   +-- train_yolo.py                YOLOv8 training helper
|   +-- make_test_model.py           Test fixture ONNX generator
|   +-- collect_wiki_locations.py    Wiki location scraper
|
+-- logs/                            Rolling async logs
+-- pom.xml                          Maven build configuration
```

---

## Development

### Dependencies

| Library | Version | Purpose |
|---|---|---|
| OpenCV | 4.9.0 | Image processing, color analysis, template matching |
| ONNX Runtime | 1.19.2 | YOLOv8 object detection and scene classification |
| JavaFX | 21.0.5 | Dashboard UI |
| JDA | 5.1.2 | Discord bot framework |
| Tess4J | 5.13.0 | Tesseract OCR integration |
| SQLite JDBC | 3.46.1.3 | Persistent storage |
| Jackson | 2.17.2 | JSON serialization |
| SLF4J + Logback | 2.0.16 / 1.5.8 | Logging |
| JUnit 5 | 5.11.0 | Testing |

### Building

```bash
mvn compile          # Compile only
mvn test             # Run all 194 tests
mvn package          # Compile + test + build fat jar
mvn javafx:run       # Run from sources with JavaFX plugin
```

### Adding Game Knowledge

Add items to `data/knowledge/items.json`:

```json
[
  {
    "id": "jasper",
    "displayName": "Jasper",
    "category": "GEMSTONE",
    "baseValue": 170.0,
    "xpPerUnit": 5.0,
    "averageCollectionRate": 0.3,
    "location": "Crystal Hollows",
    "requirement": "Mining 25"
  }
]
```

The `KnowledgeBase` loads these at startup and merges them with the built-in defaults.

### Training a Model

1. **Collect data** -- Capture frames from the Dashboard's Dataset page or import with `--import <dir>`
2. **Annotate** -- Use any YOLO-format tool (CVAT, Label Studio, Roboflow)
3. **Split** -- Run `--resplit` for stratified train/val split
4. **Export** -- Run `--export-yolo <dir>` to produce `images/`, `labels/`, and `data.yaml`
5. **Train** -- Run `python scripts/train_yolo.py <dir>/data.yaml`
6. **Load** -- Restart or press "Rescan & reload models" in the Dataset page
7. **Evaluate** -- Run `--evaluate-dataset` for confusion matrix, precision, recall, F1, and mAP50

---

## Testing

The test suite contains **194 test methods** across **24 test classes**:

| Test Area | What It Covers |
|---|---|
| `VisionTest` | Preprocessing, color analysis, blob detection, motion tracking, HUD analysis, template matching |
| `CombatAndFishingTest` | Gemstone/mithril recognition, bobber detection, bite alerts, harvest events |
| `TemporalActivityClassifierTest` | Synthetic sequences, hysteresis, ambiguity, IDLE vs UNKNOWN |
| `ConfidenceScorerTest` | Bounds, monotonicity, penalties, noisy-OR fusion |
| `DatabaseTest` | Migrations, repositories, transactions, rollback, cascade deletes, async recorder |
| `ModelLoadingTest` | Real ONNX Runtime session, letterboxing, sidecar metadata, corrupt/missing files, hot-swap |
| `AiBrainTest` | Decision cycle, state transitions, strategy selection |
| `IntelligenceTest` | Mining, fishing, and farming intelligence recommendations |
| `StrategyManagerTest` | Strategy evaluation and ranking |
| `MarketIntelligenceTest` | Price tracking, profit estimation |
| `KnowledgeBaseTest` | Item loading, JSON expansion |
| `LearningEngineTest` | Prediction accuracy, confidence adjustments |
| `NavigatorTest` | Position tracking, stuck detection |
| `WebhookNotifierTest` | Webhook delivery |
| `SustainedLoadTest` | 6-second threaded processing, bounded queue, heap checks, slow-detector stall |
| `LocationTest` | Real scoreboard reading, GUI scale variants, area matching, F3 coordinates, tracker confirmation |
| `RecognitionEngineTest` | Full pipeline integration |
| `CaptureTest` | Frame sources, reconnection, error handling |

Run tests:

```bash
mvn test                    # All tests
mvn test -Dtest=AiBrainTest # Single test class
```

### Performance

On a container CPU, a 1280x720 frame takes approximately 11 ms at 640 px analysis width (heuristics only), measured in `SustainedLoadTest`. The bounded queue drops the oldest frame when processing is slow, keeping latency and memory flat.

---

## Important Notice

This software is intended for **authorized test environments only**.

- It does **not** implement anti-cheat evasion of any kind
- Action execution (mouse/keyboard via AWT Robot) is **disabled by default** and must be explicitly enabled
- Users are solely responsible for ensuring their use complies with [Hypixel's Terms of Service](https://hypixel.net/rules)
- The computer vision and analytics components can operate in a purely passive, observation-only mode

---

## License

This project is provided as-is for educational and research purposes. See LICENSE for details.

---

## Contributing

1. Fork the repository
2. Create a feature branch
3. Ensure all 194 tests pass: `mvn test`
4. Submit a pull request with a clear description of changes

When adding new activity recognizers or intelligence modules, include corresponding test classes and update the knowledge base JSON files as needed.
