package com.sbvision;

import com.sbvision.capture.CaptureException;
import com.sbvision.capture.Frame;
import com.sbvision.capture.FrameSource;
import com.sbvision.capture.FrameSources;
import com.sbvision.capture.ImageFolderSource;
import com.sbvision.config.ConfigLoader;
import com.sbvision.logging.LogSetup;
import com.sbvision.models.dataset.DatasetManager;
import com.sbvision.models.eval.ActivityEvaluator;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.tools.SyntheticSceneGenerator;
import com.sbvision.vision.OpenCvLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Entry point. Without arguments starts the JavaFX dashboard; with arguments runs headless tools.
 * (Kept separate from the JavaFX Application class so the shaded jar starts without module flags.)
 */
public final class Launcher {
    private Launcher() {}

    public static void main(String[] args) throws Exception {
        LogSetup.installUncaughtHandler();
        Map<String, String> opts = parse(args);
        if (opts.containsKey("help")) { usage(); return; }
        if (opts.containsKey("verbose")) LogSetup.setRootLevel("DEBUG");
        Path cfg = Path.of(opts.getOrDefault("config", ConfigLoader.DEFAULT_PATH.toString()));

        if (opts.containsKey("generate-samples")) {
            OpenCvLoader.ensureLoaded();
            int n = Integer.parseInt(opts.getOrDefault("count", "12"));
            SyntheticSceneGenerator.writeSamples(Path.of(opts.get("generate-samples")), n);
            System.out.println("Wrote synthetic samples to " + opts.get("generate-samples"));
        } else if (opts.containsKey("read-text") || opts.containsKey("learn-glyphs")) {
            System.exit(textTools(cfg, opts));
        } else if (opts.containsKey("headless")) {
            System.exit(headless(cfg, opts));
        } else if (opts.containsKey("evaluate")) {
            System.exit(evaluateFolder(cfg, Path.of(opts.get("evaluate"))));
        } else if (opts.containsKey("import") || opts.containsKey("export-yolo") || opts.containsKey("resplit")
                || opts.containsKey("evaluate-dataset")) {
            System.exit(datasetTools(cfg, opts));
        } else {
            System.setProperty("sbvision.config", cfg.toString());
            if (opts.containsKey("source")) System.setProperty("sbvision.source", opts.get("source"));
            if (opts.containsKey("autostart")) System.setProperty("sbvision.autostart", "true");
            if (opts.containsKey("page")) System.setProperty("sbvision.page", opts.get("page"));
            com.sbvision.ui.VisionApp.launchApp(args);
        }
    }

    /** Replays a source deterministically (every frame processed, nothing dropped) and prints results. */
    static int headless(Path cfg, Map<String, String> opts) {
        String spec = opts.get("source");
        if (spec == null) { System.err.println("--headless requires --source <spec>"); return 2; }
        int max = Integer.parseInt(opts.getOrDefault("frames", "0"));
        boolean persist = !opts.containsKey("no-db");
        try (AppContext ctx = new AppContext(new ConfigLoader(cfg), persist)) {
            ctx.engine().setPreviewEnabled(false);
            Map<Activity, Integer> counts = new HashMap<>();
            int n = 0;
            try (FrameSource src = FrameSources.fromSpec(spec)) {
                src.open();
                Optional<Frame> f;
                while ((max <= 0 || n < max) && (f = src.next()).isPresent()) {
                    try (Frame frame = f.get()) {
                        RecognitionResult r = ctx.engine().process(frame);
                        if (r == null) continue;
                        n++;
                        counts.merge(r.state().activity(), 1, Integer::sum);
                        System.out.printf(Locale.ROOT, "%-28s %-8s conf=%.2f  combat=%.2f fishing=%.2f mining=%.2f farming=%.2f  %5.1fms  objects=%d  [%s] %s%n",
                                frame.sourceId(), r.state().activity(), r.state().confidence(), r.frameScore(Activity.COMBAT),
                                r.frameScore(Activity.FISHING), r.frameScore(Activity.MINING), r.frameScore(Activity.FARMING), r.processingMillis(),
                                r.objects().size(), r.location() == null ? "-" : r.location().describe(), r.events().isEmpty() ? "" : r.events().stream().map(e -> e.type()).toList());
                    }
                }
            } catch (CaptureException | IllegalArgumentException e) {
                System.err.println("Source error: " + e.getMessage());
                return 1;
            }
            ctx.recorder().flush(5000);
            var perf = ctx.engine().performance().snapshot();
            System.out.printf(Locale.ROOT, "%nProcessed %d frames, avg %.1f ms, p95 %.1f ms, errors %d%nState distribution: %s%n",
                    n, perf.avgMillis(), perf.p95Millis(), perf.errors(), counts);
            System.out.println("Model: " + ctx.modelManager().status().message());
        }
        return 0;
    }

    /** Evaluates single-frame activity recognition on a folder with mining/ fishing/ farming/ idle/ sub-folders. */
    static int evaluateFolder(Path cfg, Path root) throws IOException {
        try (AppContext ctx = new AppContext(new ConfigLoader(cfg), false)) {
            ctx.engine().setPreviewEnabled(false);
            ActivityEvaluator ev = new ActivityEvaluator(ctx.config().classifier);
            long seq = 0;
            try (Stream<Path> dirs = Files.list(root)) {
                for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                    Activity expected;
                    try { expected = Activity.valueOf(dir.getFileName().toString().toUpperCase(Locale.ROOT)); }
                    catch (IllegalArgumentException e) { System.err.println("Skipping folder " + dir); continue; }
                    ImageFolderSource src = new ImageFolderSource(dir);
                    try {
                        src.open();
                    } catch (CaptureException e) {
                        System.err.println(e.getMessage());
                        continue;
                    }
                    Optional<Frame> f;
                    while ((f = src.next()).isPresent()) {
                        ctx.engine().reset();
                        try (Frame frame = new Frame(seq++, Instant.now(), f.get().image(), f.get().sourceId())) {
                            RecognitionResult r = ctx.engine().process(frame);
                            if (r != null) ev.add(frame.sequence(), expected, r);
                        }
                    }
                }
            }
            System.out.println(ActivityEvaluator.format(ev.report()));
        }
        return 0;
    }

    static int datasetTools(Path cfg, Map<String, String> opts) throws IOException {
        try (AppContext ctx = new AppContext(new ConfigLoader(cfg), true)) {
            DatasetManager ds = ctx.dataset();
            if (opts.containsKey("import")) {
                List<String> classes = opts.containsKey("classes") ? List.of(opts.get("classes").split(",")) : null;
                System.out.println("Imported " + ds.importFolder(Path.of(opts.get("import")), classes) + " images");
            }
            if (opts.containsKey("resplit")) System.out.println("Validation images per label: " + ds.resplitStratified(42));
            if (opts.containsKey("export-yolo")) {
                System.out.println("Exported classes: " + ds.exportYolo(Path.of(opts.get("export-yolo"))));
            }
            if (opts.containsKey("evaluate-dataset")) {
                ctx.engine().setPreviewEnabled(false);
                var r = ctx.evaluation().evaluateActivities(ctx.engine(), DatasetManager.VAL, null);
                System.out.println(ActivityEvaluator.format(r));
                if (ctx.modelManager().detector().isReady()) {
                    var d = ctx.evaluation().evaluateDetector(ctx.modelManager().detector(), DatasetManager.VAL,
                            ctx.modelRepository().active().map(v -> v.id()).orElse(null));
                    System.out.printf(Locale.ROOT, "Detector: P=%.3f R=%.3f F1=%.3f mAP50=%.3f (TP=%d FP=%d FN=%d)%n",
                            d.precision(), d.recall(), d.f1(), d.map50(), d.tp(), d.fp(), d.fn());
                } else {
                    System.out.println("Detector evaluation skipped: " + ctx.modelManager().status().message());
                }
            }
            System.out.println("Dataset: " + ctx.dataset().repository().counts() + ", annotations="
                    + ctx.dataset().repository().annotationCount());
        }
        return 0;
    }

    static int textTools(Path cfg, Map<String, String> opts) throws IOException {
        OpenCvLoader.ensureLoaded();
        var config = new ConfigLoader(cfg).load();
        Path bankPath = Path.of(opts.getOrDefault("glyphs", config.location.glyphBank));
        var bank = com.sbvision.vision.text.GlyphBank.load(bankPath);
        if (opts.containsKey("learn-glyphs")) {
            int added = com.sbvision.tools.TextTools.learn(bank, Path.of(opts.get("learn-glyphs")), System.out);
            bank.save(bankPath);
            System.out.printf("Learned %d new glyph(s); bank now has %d glyphs for %d characters -> %s%n",
                    added, bank.size(), bank.characterCount(), bankPath);
            return 0;
        }
        org.opencv.core.Rect region = null;
        if (opts.containsKey("region")) {
            String[] p = opts.get("region").split(",");
            region = new org.opencv.core.Rect(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()),
                    Integer.parseInt(p[2].trim()), Integer.parseInt(p[3].trim()));
        }
        com.sbvision.tools.TextTools.readText(bank, Path.of(opts.get("read-text")), region, System.out);
        return 0;
    }

    static Map<String, String> parse(String[] args) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (!a.startsWith("--")) continue;
            String key = a.substring(2);
            if (i + 1 < args.length && !args[i + 1].startsWith("--")) m.put(key, args[++i]);
            else m.put(key, "true");
        }
        return m;
    }

    static void usage() {
        System.out.println("""
                SkyBlock Vision AI
                  (no arguments)                         start the JavaFX dashboard
                  [--source <spec>] [--autostart] [--page <name>]
                                                         dashboard with a preset source, optionally started immediately
                  --headless --source <spec> [--frames N] [--no-db]
                                                         replay a source and print per-frame recognition
                      <spec>: screen | screen:x,y,w,h | folder:<dir> | image:<file> | video:<file>
                  --evaluate <dir>                       confusion matrix on <dir>/{mining,fishing,farming,idle}/*.png
                  --generate-samples <dir> [--count N]   write SYNTHETIC test scenes (not real screenshots)
                  --import <dir> [--classes a,b,c]       import labelled screenshots (+ YOLO .txt boxes) into the dataset
                  --resplit                              stratified train/val re-split of the dataset
                  --export-yolo <dir>                    export annotations in Ultralytics YOLO format
                  --evaluate-dataset                     evaluate on the validation split and store results
                  --read-text <image> [--region x,y,w,h] print the HUD text lines read from a screenshot
                  --learn-glyphs <labels.json>           teach the font reader from screenshots with known text
                  --glyphs <file>                        glyph bank to use (default font/glyphs.json)
                  --config <file>                        config file (default config/config.json)
                  --verbose                              debug logging
                """);
    }
}
