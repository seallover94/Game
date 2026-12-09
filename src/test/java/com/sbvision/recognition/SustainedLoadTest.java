package com.sbvision.recognition;

import com.sbvision.TestSupport;
import com.sbvision.capture.CapturePipeline;
import com.sbvision.capture.Frame;
import com.sbvision.capture.FrameSource;
import com.sbvision.config.AppConfig;
import com.sbvision.models.Detection;
import com.sbvision.models.ObjectDetector;
import com.sbvision.tools.SyntheticSceneGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.opencv.core.Mat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the full threaded pipeline under load and checks it stays bounded and responsive. */
class SustainedLoadTest {
    @BeforeAll static void init() { TestSupport.init(); }

    /** Live-like source producing 1280x720 frames cycling through activities. */
    static final class SceneSource implements FrameSource {
        private final Mat[] scenes;
        private long seq;
        SceneSource() {
            SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 5);
            scenes = new Mat[]{g.render(Activity.MINING), g.render(Activity.FISHING), g.render(Activity.FARMING)};
        }
        public String id() { return "scenes"; }
        public void open() {}
        public Optional<Frame> next() {
            Mat m = scenes[(int) ((seq / 30) % scenes.length)].clone();
            return Optional.of(new Frame(seq++, Instant.now(), m, id()));
        }
        public boolean isFinite() { return false; }
        public void close() {}
    }

    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    void sustainedProcessingStaysBoundedAndStable() throws Exception {
        AppConfig cfg = TestSupport.config();
        cfg.processing.previewEnabled = true;
        AtomicInteger results = new AtomicInteger();
        try (RecognitionEngine engine = TestSupport.engine(cfg);
             CapturePipeline pipeline = new CapturePipeline(new SceneSource(), 4, 60, false, 3, 10)) {
            engine.addListener(r -> results.incrementAndGet());
            pipeline.start();
            engine.start(pipeline);
            Runtime rt = Runtime.getRuntime();
            System.gc();
            long heapStart = rt.totalMemory() - rt.freeMemory();
            long end = System.currentTimeMillis() + 6000;
            while (System.currentTimeMillis() < end) {
                assertTrue(pipeline.queueSize() <= 4, "queue bounded");
                Thread.sleep(100);
            }
            engine.stop();
            System.gc();
            long heapEnd = rt.totalMemory() - rt.freeMemory();
            var perf = engine.performance().snapshot();
            assertTrue(results.get() > 30, "processed " + results.get());
            assertEquals(0, perf.errors());
            assertTrue(perf.p95Millis() < 1000, "p95 " + perf.p95Millis());
            assertTrue(heapEnd - heapStart < 200L * 1024 * 1024, "heap growth " + (heapEnd - heapStart) / 1048576 + " MB");
            System.out.printf("sustained: %d frames, %.1f fps, avg %.1f ms, p95 %.1f ms, dropped %d%n",
                    results.get(), perf.fps(), perf.avgMillis(), perf.p95Millis(), pipeline.droppedCount());
        }
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void slowDetectorDoesNotStallCaptureOrEngine() throws Exception {
        AtomicLong calls = new AtomicLong();
        ObjectDetector slow = new ObjectDetector() {
            public List<Detection> detect(Mat bgr) {
                calls.incrementAndGet();
                try { Thread.sleep(3000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                return List.of();
            }
            public boolean isReady() { return true; }
            public List<String> labels() { return List.of(); }
            public String description() { return "slow"; }
            public void close() {}
        };
        AppConfig cfg = TestSupport.config();
        try (RecognitionEngine engine = TestSupport.engine(cfg, () -> slow);
             CapturePipeline pipeline = new CapturePipeline(new SceneSource(), 2, 30, false, 3, 10)) {
            AtomicInteger results = new AtomicInteger();
            engine.addListener(r -> results.incrementAndGet());
            pipeline.start();
            engine.start(pipeline);
            Thread.sleep(5000);
            assertTrue(results.get() >= 1, "engine keeps producing results despite detector timeouts");
            assertTrue(pipeline.capturedCount() > 50, "capture never blocked: " + pipeline.capturedCount());
            assertTrue(pipeline.droppedCount() > 0, "old frames dropped instead of queueing");
            assertTrue(pipeline.queueSize() <= 2);
        }
    }

    @Test
    void engineSurvivesCorruptInput() {
        try (RecognitionEngine e = TestSupport.engine(TestSupport.config())) {
            Mat gray = new Mat(10, 10, org.opencv.core.CvType.CV_8UC1); // wrong channel count
            try (Frame f = new Frame(0, Instant.now(), gray, "bad")) {
                assertNull(e.process(f));
            }
            assertEquals(1, e.performance().snapshot().errors());
            SyntheticSceneGenerator g = new SyntheticSceneGenerator(320, 180, 1);
            try (Frame f = new Frame(1, Instant.now(), g.render(Activity.MINING), "ok")) {
                assertNotNull(e.process(f), "recovers on the next good frame");
            }
        }
    }
}
