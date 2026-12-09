package com.sbvision.recognition;

import com.sbvision.analytics.PerformanceTracker;
import com.sbvision.capture.CapturePipeline;
import com.sbvision.capture.Frame;
import com.sbvision.config.AppConfig;
import com.sbvision.logging.RateLimitedLogger;
import com.sbvision.models.Detection;
import com.sbvision.models.ObjectDetector;
import com.sbvision.vision.BoundingBox;
import com.sbvision.vision.HudAnalyzer;
import com.sbvision.vision.HudInfo;
import com.sbvision.vision.ImagePreprocessor;
import com.sbvision.vision.MotionInfo;
import com.sbvision.vision.MotionTracker;
import com.sbvision.vision.TemplateMatcher;
import org.opencv.core.Mat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Consumer side of the pipeline. One processing thread takes frames (in order) from the bounded
 * capture queue; per frame, the detector and template matcher run concurrently, then all activity
 * recognisers run concurrently on a worker pool with a per-stage timeout. Results are smoothed by
 * the {@link TemporalActivityClassifier} and published to listeners.
 * <p>
 * Failure isolation: an exception or timeout in one recogniser yields empty evidence for that
 * activity for that frame; it never stops the engine.
 */
public final class RecognitionEngine implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(RecognitionEngine.class);
    private static final long STAGE_TIMEOUT_MS = 2000;

    private final AppConfig config;
    private final Supplier<ObjectDetector> detector;
    private volatile Supplier<com.sbvision.models.SceneClassifier> sceneClassifier = () -> com.sbvision.models.SceneClassifier.NONE;
    private final TemplateMatcher templates;
    private final List<ActivityRecognizer> recognizers;
    private final ImagePreprocessor preprocessor;
    private final MotionTracker motion = new MotionTracker();
    private final HudAnalyzer hud = new HudAnalyzer();
    private final TemporalActivityClassifier classifier;
    private final PreviewRenderer preview;
    private final PerformanceTracker perf;
    private final ExecutorService workers;
    private final List<RecognitionListener> listeners = new CopyOnWriteArrayList<>();
    private final RateLimitedLogger rlog = new RateLimitedLogger(LOG, 5000);
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile boolean previewEnabled;
    private volatile java.util.concurrent.CompletableFuture<Mat> snapshotRequest;
    private volatile com.sbvision.world.LocationReader locationReader;
    private volatile com.sbvision.world.LocationTracker locationTracker;
    private long frameCounter;
    private Thread thread;

    public RecognitionEngine(AppConfig config, Supplier<ObjectDetector> detector, TemplateMatcher templates,
                             List<ActivityRecognizer> recognizers) {
        this.config = config;
        this.detector = detector;
        this.templates = templates == null ? new TemplateMatcher(1.1) : templates;
        this.recognizers = List.copyOf(recognizers);
        this.preprocessor = new ImagePreprocessor(config.processing.analysisWidth);
        this.classifier = new TemporalActivityClassifier(config.classifier);
        this.preview = new PreviewRenderer(config.processing.previewWidth);
        this.perf = new PerformanceTracker(120, config.processing.slowFrameMillis);
        this.previewEnabled = config.processing.previewEnabled;
        AtomicInteger n = new AtomicInteger();
        ThreadFactory tf = r -> {
            Thread t = new Thread(r, "recognizer-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
        this.workers = Executors.newFixedThreadPool(Math.max(2, config.processing.workerThreads), tf);
    }

    public void setClassifier(Supplier<com.sbvision.models.SceneClassifier> c) {
        sceneClassifier = c == null ? () -> com.sbvision.models.SceneClassifier.NONE : c;
    }

    /** Enables reading the area and coordinates from the HUD text (null disables it). */
    public void setLocationReader(com.sbvision.world.LocationReader reader) {
        this.locationReader = reader;
        this.locationTracker = reader == null ? null
                : new com.sbvision.world.LocationTracker(reader.catalog(), config.location.confirmReadings);
    }

    public com.sbvision.world.LocationReader locationReader() { return locationReader; }

    public void addListener(RecognitionListener l) { listeners.add(l); }
    public void removeListener(RecognitionListener l) { listeners.remove(l); }
    public void setPreviewEnabled(boolean b) { previewEnabled = b; }
    public PerformanceTracker performance() { return perf; }
    public boolean isRunning() { return running.get(); }

    /** Starts consuming frames from the pipeline on a dedicated thread. */
    public synchronized void start(CapturePipeline pipeline) {
        if (running.getAndSet(true)) throw new IllegalStateException("Engine already running");
        reset();
        thread = Thread.ofPlatform().name("recognition").daemon(true).start(() -> {
            LOG.info("Recognition started on {}", pipeline.sourceId());
            try {
                while (running.get() && !pipeline.isDone()) {
                    Frame f = pipeline.poll(100, TimeUnit.MILLISECONDS);
                    if (f == null) continue;
                    try (f) {
                        process(f);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                running.set(false);
                LOG.info("Recognition stopped");
            }
        });
    }

    public synchronized void stop() {
        running.set(false);
        if (thread != null) {
            thread.interrupt();
            try { thread.join(3000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            thread = null;
        }
    }

    /**
     * Requests a full-resolution copy of the next processed frame (for dataset collection).
     * The caller owns (and must release) the returned Mat.
     */
    public java.util.concurrent.CompletableFuture<Mat> requestSnapshot() {
        java.util.concurrent.CompletableFuture<Mat> f = new java.util.concurrent.CompletableFuture<>();
        snapshotRequest = f;
        return f;
    }

    /** Resets all temporal state (call when switching sources). */
    public void reset() {
        motion.reset();
        hud.reset();
        classifier.reset();
        var lt = locationTracker;
        if (lt != null) lt.reset();
        recognizers.forEach(ActivityRecognizer::reset);
    }

    /**
     * Processes one frame synchronously and notifies listeners. Returns null only if the frame
     * could not be processed at all (the error is logged and counted). Does not close the frame.
     */
    public RecognitionResult process(Frame frame) {
        long t0 = System.nanoTime();
        var snap = snapshotRequest;
        if (snap != null) {
            snapshotRequest = null;
            snap.complete(frame.image().clone());
        }
        try {
            RecognitionResult r = analyze(frame, t0);
            for (RecognitionListener l : listeners) {
                try {
                    l.onResult(r);
                } catch (RuntimeException e) {
                    rlog.warn("listener", "Recognition listener failed: " + e.getMessage(), e);
                }
            }
            return r;
        } catch (RuntimeException e) {
            perf.recordError();
            rlog.warn("frame", "Failed to process frame " + frame.sequence() + ": " + e, e);
            return null;
        }
    }

    private RecognitionResult analyze(Frame frame, long t0) {
        var locReader = locationReader;
        var locTracker = locationTracker;
        boolean readLocation = locReader != null && config.location.enabled
                && frameCounter++ % Math.max(1, config.location.everyNFrames) == 0;
        Mat full = frame.image();
        Future<com.sbvision.world.LocationReading> locFuture = readLocation ? workers.submit(() -> locReader.read(full)) : null;
        Mat bgr = preprocessor.resize(frame.image());
        Mat hsv = ImagePreprocessor.toHsv(bgr);
        Mat gray = ImagePreprocessor.toGray(bgr);
        ObjectDetector det = detector.get();
        boolean modelActive = det != null && det.isReady();

        Future<List<Detection>> detFuture = modelActive ? workers.submit(() -> det.detect(bgr)) : null;
        com.sbvision.models.SceneClassifier cls = sceneClassifier.get();
        Future<Map<Activity, Double>> clsFuture = cls != null && cls.isReady() ? workers.submit(() -> cls.classify(bgr)) : null;
        Future<List<TemplateMatcher.Match>> tmFuture = templates.size() > 0 ? workers.submit(() -> templates.match(gray)) : null;
        MotionInfo mi = motion.update(bgr);
        HudInfo hi = hud.analyze(hsv);
        List<Detection> detections = await(detFuture, "detector", List.of());
        List<TemplateMatcher.Match> matches = await(tmFuture, "templates", List.of());
        Map<Activity, Double> scene = await(clsFuture, "scene classifier", Map.of());
        modelActive |= clsFuture != null;

        try (FrameAnalysis fa = new FrameAnalysis(frame.sequence(), frame.timestamp(), bgr, hsv, gray, mi, hi,
                detections, matches, modelActive, scene)) {
            Map<Activity, Future<ActivityEvidence>> futures = new EnumMap<>(Activity.class);
            for (ActivityRecognizer r : recognizers) futures.put(r.activity(), workers.submit(() -> r.analyze(fa)));
            Map<Activity, ActivityEvidence> evidence = new EnumMap<>(Activity.class);
            for (var e : futures.entrySet()) {
                evidence.put(e.getKey(), await(e.getValue(), e.getKey() + " recognizer",
                        ActivityEvidence.empty(e.getKey(), "recognizer failed")));
            }

            Map<Activity, Double> scores = new EnumMap<>(Activity.class);
            List<RecognizedObject> objects = new ArrayList<>();
            List<VisionEvent> events = new ArrayList<>();
            for (ActivityEvidence ev : evidence.values()) {
                scores.put(ev.activity(), ev.score());
                objects.addAll(ev.objects());
                events.addAll(ev.events());
            }
            ActivityState state = classifier.update(scores, mi.globalChange());
            com.sbvision.world.LocationReading reading = await(locFuture, "location reader", null);
            com.sbvision.world.PlayerLocation location = locTracker == null ? com.sbvision.world.PlayerLocation.UNKNOWN
                    : reading != null ? locTracker.update(reading, frame.timestamp()) : locTracker.current();

            BufferedImage img = previewEnabled ? preview.render(bgr, objects, state) : null;
            double ms = (System.nanoTime() - t0) / 1e6;
            perf.record(ms);
            if (ms > config.processing.slowFrameMillis) {
                rlog.warn("slow", String.format("Slow frame %d: %.1f ms", frame.sequence(), ms), null);
            }
            return new RecognitionResult(frame.sequence(), frame.timestamp(), frame.sourceId(), state, evidence,
                    List.copyOf(objects), List.copyOf(events), mi, hi, ms, modelActive, img, location, reading);
        }
    }

    private <T> T await(Future<T> f, String what, T fallback) {
        if (f == null) return fallback;
        try {
            return f.get(STAGE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            f.cancel(true);
            rlog.warn("timeout-" + what, what + " exceeded " + STAGE_TIMEOUT_MS + " ms; skipped for this frame", null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            Throwable c = e.getCause() != null ? e.getCause() : e;
            rlog.warn("error-" + what, what + " failed: " + c, c);
        }
        return fallback;
    }

    /** Scale factor from analysis coordinates to original frame coordinates. */
    public static BoundingBox toOriginal(BoundingBox b, int analysisWidth, int originalWidth) {
        double s = originalWidth <= analysisWidth ? 1.0 : (double) originalWidth / analysisWidth;
        return b.scale(s, s);
    }

    @Override
    public void close() {
        stop();
        workers.shutdownNow();
        motion.close();
    }
}
