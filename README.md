# SkyBlock Vision AI

A Java 21 desktop application that **watches** Hypixel SkyBlock gameplay and recognises what the
player is doing — **combat**, **fishing**, **mining**, **farming**, **idle** or **unknown** — in real time, with
confidence scores, recognised objects, visual events, analytics, and a dataset/evaluation workflow
for improving accuracy with labelled data.

It is a computer-vision and analytics tool. It only reads pixels from the screen (or from saved
screenshots/videos); it never sends keyboard or mouse input and does not automate gameplay.

![Dashboard](docs/dashboard.png)

---

## What works today, and what still needs your data

Here is what the app can and cannot do right now:

| Capability | Status |
|---|---|
| Screen, image-folder and video capture, bounded frame queue, reconnects | Done and tested |
| Colour, motion and HUD heuristics for each activity, with events | Done. Tested on **synthetic** scenes only |
| Temporal activity classifier (smoothing, ambiguity, hysteresis, IDLE/UNKNOWN) | Done and tested |
| ONNX Runtime YOLO detector (YOLOv8/v11 and v5 exports), hot-swapping, versioning | Done. Tested with a tiny ONNX test fixture |
| Dataset capture/import, labels, boxes, stratified split, YOLO export | Done and tested |
| Evaluation: confusion matrix, precision/recall/F1/mAP50, FP/FN tracking | Done and tested |
| JavaFX dashboard: up to 8 pages | Done |
| **Location:** scoreboard area and F3 coordinates read from the HUD text, matched to 310 wiki areas, stored with every event | Done. The font reader is tested on a real scoreboard screenshot, but it **knows only 39 characters so far**. Teach it the rest from your own screenshots (see [World and location](#world-and-location)) |
| Scene classifier support (YOLOv8-cls ONNX, blended into scores) | Done and tested |
| **A trained SkyBlock model** | **Not included.** A test model trained on wiki screenshots was too biased to ship. See [docs/REAL_WORLD_EVALUATION.md](docs/REAL_WORLD_EVALUATION.md) |
| **Measured accuracy on real screenshots** | **Poor for the colour rules alone.** They catch only 2% of real mining-location shots (on images held out from tuning). Details in [docs/REAL_WORLD_EVALUATION.md](docs/REAL_WORLD_EVALUATION.md) |

The heuristics use HSV colour ranges taken from vanilla textures, frame differencing, and the
standard Minecraft HUD layout. On the synthetic test scenes they score 100%, but **those scenes
are simplified, so that number says nothing about real gameplay.** Real screenshots add shaders,
resource packs, lighting, particles and GUI scaling. Expect to tune `colorOverrides` and, above
all, to train a model on real labelled frames. The app never learns automatically: accuracy only
improves when you collect labelled data, train, and evaluate.

---

## Requirements

- JDK 21 or newer
- Maven 3.9 or newer
- Windows, macOS or Linux on x86-64 or arm64. OpenCV, ONNX Runtime, JavaFX and SQLite natives come from Maven.
- For live capture, run Minecraft in windowed or borderless mode on the same machine.
- Optional, for training: Python 3.9+ with `pip install ultralytics`

## Build and run

```bash
mvn clean package                    # compile + run all 99 tests + build the fat jar
java -jar target/skyblock-vision-1.0.0-all.jar          # start the dashboard

# or straight from sources
mvn javafx:run
```

The fat jar is about 230 MB because it bundles OpenCV and ONNX Runtime natives for every
platform. On first start the app writes `config/config.json`, `data/skyblock-vision.db` and `logs/`.

### Try it without Minecraft

```bash
J=target/skyblock-vision-1.0.0-all.jar
java -jar $J --generate-samples samples --count 12       # SYNTHETIC scenes in samples/{combat,fishing,mining,farming,idle}
java -jar $J --evaluate samples                          # confusion matrix per activity
java -jar $J --headless --source folder:samples/fishing  # per-frame output + events
java -jar $J --source folder:samples/mining --autostart  # dashboard replaying a folder
```

Use your own recordings the same way: `--source folder:<dir of screenshots>`,
`--source image:<file.png>` or `--source video:<file.mp4|avi>`.

### Command line

```
(no arguments)                         start the JavaFX dashboard
[--source <spec>] [--autostart]        dashboard with a preset source, optionally started immediately
--headless --source <spec> [--frames N] [--no-db]
                                       replay a source and print per-frame recognition
    <spec>: screen | screen:x,y,w,h | folder:<dir> | image:<file> | video:<file>
--evaluate <dir>                       confusion matrix on <dir>/{combat,fishing,mining,farming,idle}/*.png
--generate-samples <dir> [--count N]   write SYNTHETIC test scenes (not real screenshots)
--import <dir> [--classes a,b,c]       import labelled screenshots (+ YOLO .txt boxes) into the dataset
--resplit                              stratified train/val re-split of the dataset
--export-yolo <dir>                    export annotations in Ultralytics YOLO format
--evaluate-dataset                     evaluate on the validation split and store results
--read-text <image> [--region x,y,w,h] print the HUD text lines read from a screenshot
--learn-glyphs <labels.json>           teach the font reader from screenshots with known text
--page <name>                          open the dashboard on a page (e.g. World)
--config <file>                        config file (default config/config.json)
--verbose                              debug logging
```

---

## Using the dashboard

| Page | Contents |
|---|---|
| **Dashboard** | Live annotated preview, detected activity and confidence, per-frame score per activity, recognised objects, FPS, latency avg/p95, CPU, heap, captured/dropped frames, model status, recognition history and events |
| **Combat / Fishing / Mining / Farming** (enabled ones only) | Per-frame vs smoothed score chart, feature breakdown (why the score is what it is), objects and events for that activity |
| **World** | Current area, island and coordinates; what the wiki says lives there; every area visited with its events; a map of events by X/Z; a panel to teach the text reader new characters |
| **Analytics** | Time per activity (this run and all time), event counts, recent sessions, stored model evaluations |
| **Dataset** | Capture the current frame with a label, import folders, stratified re-split, export to YOLO, evaluate, rescan and reload models, model version list |
| **Settings** | Capture, processing, classifier and model settings. Classifier thresholds apply live. Analysis width and worker threads need a restart |

For live capture, set the source to `screen:x,y,w,h` covering the Minecraft window. That is
cheaper and more accurate than full-screen capture. Use the default GUI scale (Auto/3) so the HUD
regions line up.

---

## How recognition works

```
capture thread ──► bounded queue (drop oldest) ──► recognition thread
                                                    ├─ resize to analysisWidth, HSV + gray
                                                    ├─ motion tracker   (frame differencing)
                                                    ├─ HUD analyser     (scoreboard / chat / title / action bar)
                                                    ├─ ONNX detector    ┐ in parallel, 2 s timeout
                                                    ├─ template matcher ┘
                                                    ├─ Combat / Fishing / Mining / Farming recognisers (parallel, isolated)
                                                    ├─ temporal classifier → ActivityState
                                                    └─ listeners: UI (latest-only), async SQLite recorder
```

**Per-activity score.** Each recogniser turns its cues into normalised features in [0, 1]. Penalty
features have negative weights. The weighted sum goes through a rescaled sigmoid (`ConfidenceScorer`),
then is fused with model and template evidence by noisy-OR:
`score = 1 − (1−heuristic)(1−model)(1−template)`. The feature breakdown on each activity page shows
exactly which cues contributed.

| Activity | Cues | Events |
|---|---|---|
| Mining | gemstone veins (saturated stained-glass blobs: ruby, amber, topaz, jade, sapphire, amethyst, jasper), mithril coverage, stone dominance, enclosure (darkness), focused change at the crosshair; penalised by foliage and water | `BLOCK_BROKEN` |
| Combat | red/green health nametags (`Zombie 100/100❤`), floating damage numbers, pink/purple boss bar at the top, red player-hurt flash | `DAMAGE_DEALT`, `PLAYER_HURT`, `BOSS_BAR_SHOWN`, `MOB_KILLED` |
| Fishing | water **or lava** coverage, red/white bobber surrounded by fluid (tracked across frames), red `!!!` bite alert, sea creature nametag appearing after a bite | `BOBBER_CAST`, `BOBBER_DIP`, `BITE_ALERT`, `LINE_REELED`, `CATCH_NOTIFICATION`, `SEA_CREATURE_SPAWNED` |
| Farming | crop colours and dominant crop type (wheat, pumpkin, melon, nether wart, cocoa, sugar cane), crop green, farmland; penalised by water and stone | `CROP_HARVESTED` |

HUD analysis measures text density (bright glyph pixels with a drop shadow) in the scoreboard,
chat, title and action-bar regions, and emits `HUD_*` change events. This is not OCR: it cannot
read the scoreboard location text.

**Temporal classifier.** It keeps a linearly weighted moving average over `windowSize` frames, then applies these rules:

- **Activity:** the best smoothed score is at least `minConfidence` and leads the runner-up by at least `ambiguityMargin`.
- **UNKNOWN (ambiguous):** two activities are too close to call.
- **IDLE:** every score is below `idleThreshold` and motion is low.
- **UNKNOWN:** everything else.

A different state must win `switchFrames` consecutive frames before the reported state changes,
so a single odd frame cannot flip the result.

**Model labels.** `LabelTaxonomy` maps detector classes to activities. Use well-known names such
as `bobber`, `bite_alert`, `sea_creature`, `ruby`, `sapphire`, `mithril`, `titanium`, `*_ore`,
`block_crack`, `wheat`, `carrot`, `pumpkin`, `nether_wart` and `sugar_cane`, or any label prefixed
with `combat_`, `mob_`, `mining_`, `fishing_` or `farming_`.

---

## World and location

The app learns where things are by **watching while you play**. It never moves your character or
sends any input.

- **Area:** the scoreboard sidebar shows `⏣ <area>`. The app reads that line with a pixel-exact
  Minecraft font reader and matches it against 310 locations from the SkyBlock wiki
  (`config/world/locations.json`, built by `scripts/collect_wiki_locations.py`, CC BY-SA 3.0).
  The area only changes after two matching readings in a row.
- **Coordinates:** with the F3 screen open it also reads X/Y/Z (both the modern `XYZ: a / b / c`
  line and the 1.8.9 `x:` / `y:` / `z:` lines).
- **Map:** every event (sea creature, bite, kill, boss bar…) is stored with the area, island and
  coordinates. The **World** page lists the areas you visited with their events and draws a map of
  the events, plus what the wiki says lives in your current area.

### Teaching the font reader

The Minecraft font is a fixed bitmap font, so the reader matches each character exactly once it has
seen it. It needs to be shown each character once from a labelled screenshot. Out of the box it
knows **39 characters**, learned from the one real scoreboard screenshot on the wiki
(`font/labels/`): digits except 4 are there, and so are `W i n t e r h V l a g w y p x m . : /`,
`⏣` and the bold title letters. Unknown characters read as `?`. Area matching tolerates a few of
them, but most area names need more letters.

There are two ways to teach it:

1. **Dashboard:** open **World**, click *Grab current HUD lines*, type what each line really says
   (`?` for icons) and press *Learn*. It is saved to `font/glyphs.json` straight away.
2. **Command line:** add screenshots to `font/labels/` with their text in `labels.json` and run
   `--learn-glyphs font/labels/labels.json`. Check any screenshot with `--read-text shot.png`.

A label whose character count does not match, or that contradicts a character already learned, is
refused, so a typo cannot corrupt the bank. The reader needs the game at its real resolution:
screen capture is fine, but scaled or heavily compressed images will not read.

---

## Training a model

There are two kinds of model. Drop either into `models/`; the app detects which kind it is.

- **Scene classifier.** Needs only a label per image saying which activity it shows, so it is
  the easiest place to start. Put images in `train/<combat|fishing|mining|farming|idle>/` and
  `val/<…>/`, then run
  `yolo classify train data=<dir> model=yolov8n-cls.pt imgsz=224`, export with `format=onnx`,
  and copy the result into `models/`. Its output is blended into each activity's score at 60% weight.
- **Object detector.** Needs boxes drawn around objects. Follow the steps below.

The detector needs real, labelled SkyBlock screenshots.

1. **Collect.** On the Dataset page, pick a label and press *Capture current frame* while playing.
   Or put screenshots in `my_shots/{combat,fishing,mining,farming,idle}/` and run `--import my_shots`.
2. **Annotate boxes.** Use any YOLO-format annotation tool (CVAT, Label Studio, Roboflow, labelImg).
   Put the `.txt` file next to each image, then import with `--import my_shots --classes bobber,ruby,wheat,...`.
   Boxes can also be added in code with `DatasetManager.annotate*`.
3. **Split.** Run `--resplit`. It is stratified per activity, so every class appears in validation.
4. **Export.** Run `--export-yolo export/`. This writes `images/`, `labels/` and `data.yaml`.
5. **Train.** Run `python scripts/train_yolo.py export/data.yaml`. This uses Ultralytics YOLOv8n,
   exports to ONNX, and copies the model into `models/`.
6. **Load.** Restart the app or press *Rescan & reload models*. Each file is registered with a SHA-256 version.
7. **Evaluate.** Run `--evaluate-dataset` or press *Evaluate*. This gives an activity confusion
   matrix and detector precision, recall, F1 and mAP50. Every false positive and false negative is
   stored in `error_cases` for review. Add those frames to the dataset and repeat from step 2.

Aim for hundreds of boxes per class. Vary biome, time of day, resource pack, FOV and GUI scale.

---

## Configuration (`config/config.json`)

| Section | Key | Meaning |
|---|---|---|
| capture | `source`, `targetFps`, `queueCapacity`, `loopFiniteSources`, `maxReconnectAttempts`, `reconnectBackoffMillis` | Where frames come from and how the bounded queue behaves |
| activities | `enabledActivities` (default config: `["COMBAT","FISHING"]`; empty = all) | Which recognisers run and which pages the UI shows |
| processing | `analysisWidth`, `workerThreads`, `slowFrameMillis`, `previewEnabled`, `previewWidth`, `templatesDir`, `templateThreshold` | Resolution and parallelism |
| classifier | `windowSize`, `minConfidence`, `ambiguityMargin`, `switchFrames`, `idleThreshold`, `idleMotionThreshold` | Temporal decision rule |
| model | `modelsDir`, `activeModel`, `confidenceThreshold`, `nmsIouThreshold`, `intraOpThreads` | ONNX detector |
| location | `enabled`, `everyNFrames`, `glyphBank`, `catalog`, `scoreboardRegion`, `debugRegion`, `minAreaSimilarity`, `confirmReadings` | Reading the area and coordinates from the HUD text |
| storage | `databasePath`, `datasetDir`, `persistEveryNFrames` | SQLite and dataset locations |
| colorOverrides | `{"water": {"hLow":98,"sLow":120,"vLow":60,"hHigh":122,"sHigh":230,"vHigh":235}}` | Retune any colour range in `ColorProfiles` (OpenCV HSV: H 0–180) without recompiling |

Invalid values are clamped and logged. An unreadable file falls back to defaults.

## Project structure

```
src/main/java/com/sbvision/
├── Launcher.java, AppContext.java   entry point / composition root
├── capture/      FrameSource (screen, folder, video), CapturePipeline (bounded queue, reconnect), MatConverter
├── vision/       preprocessing, colour ranges/blobs, MotionTracker, HudAnalyzer, TemplateMatcher, OpenCvLoader
│   └── text/     PixelTextReader (Minecraft font reader), GlyphBank
├── world/        WorldCatalog (wiki areas), LocationReader, LocationTracker, PlayerLocation
├── recognition/  Activity, FrameAnalysis, ConfidenceScorer, TemporalActivityClassifier, RecognitionEngine
├── activities/   combat/, fishing/, mining/, farming/ recognisers + shared base
├── models/       ONNX YOLO detector, decoder/NMS, ModelManager, LabelTaxonomy, dataset/, eval/
├── analytics/    PerformanceTracker, SystemMonitor, ActivityStatistics
├── database/     SQLite + migrations, repositories, async recorder
├── ui/           JavaFX app and pages
├── config/       AppConfig + ConfigLoader
├── logging/      runtime log control, rate-limited logger
└── tools/        SyntheticSceneGenerator (test scenes), TextTools (--read-text, --learn-glyphs)
config/  config/world/  font/  models/  templates/  scripts/  src/test/
```

## Performance and robustness

- Capture and recognition run on separate threads with a **bounded queue that drops the oldest
  frame**. Latency stays bounded and memory stays flat when processing is slow.
- The detector, template matcher and recognisers run in parallel with a **2 s stage timeout**.
  When a stage throws or times out, only that stage's evidence is lost for that frame.
- The UI polls the latest result at 8 Hz, so a fast or slow engine never floods the FX thread.
  Database writes are sampled, batched and asynchronous.
- Native `Mat` memory is released deterministically (`Frame` and `FrameAnalysis` are `AutoCloseable`).
- Logs go to `logs/skyblock-vision.log` (rolling, async), and per-frame warnings are rate-limited.
- On a container CPU, a 1280×720 frame takes about 11 ms on average at a 640 px analysis width
  (heuristics only). That figure comes from `SustainedLoadTest`.

## Tests

`mvn test` runs 99 tests:

- **Screenshot processing:** preprocessing, colour and blob analysis, motion, HUD, template matching, Mat conversion.
- **Object recognition:** gemstones and mithril, bobber, bite alert, harvest events.
- **Activity classification:** synthetic sequences, temporal hysteresis, ambiguity, IDLE vs UNKNOWN.
- **Confidence scoring:** bounds, monotonicity, penalties, noisy-OR.
- **Database:** migrations, repositories, transactions and rollback, cascade deletes, async recorder.
- **Model loading:** a real ONNX Runtime session on `tiny_yolov8_test.onnx`, letterboxing, sidecar metadata, corrupt or missing files, hot-swap.
- **Error handling:** recogniser exceptions, corrupt frames, capture reconnect and give-up.
- **Sustained load:** 6 s of threaded processing with bounded queue and heap checks, plus a slow-detector stall test.
- **Video and folder replay:** no Minecraft needed.
- **Location:** reading a real wiki scoreboard screenshot, the same text at another GUI scale and inside a busy game-like frame, label checks, area matching with unknown characters, F3 coordinate formats, tracker confirmation and expiry, events stored with their area and coordinates.

`tiny_yolov8_test.onnx` is a test fixture produced by `scripts/make_test_model.py`. It returns
fixed outputs, so it checks the inference plumbing and detects nothing real.
