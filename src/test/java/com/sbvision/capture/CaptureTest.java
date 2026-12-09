package com.sbvision.capture;

import com.sbvision.TestSupport;
import com.sbvision.recognition.Activity;
import com.sbvision.tools.SyntheticSceneGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opencv.core.Mat;
import org.opencv.core.Size;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.videoio.VideoWriter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class CaptureTest {
    @BeforeAll static void init() { TestSupport.init(); }

    @Test
    void folderSourceReadsImagesInOrderAndSkipsJunk(@TempDir Path dir) throws Exception {
        SyntheticSceneGenerator.writeSamples(dir, 2);
        Path mining = dir.resolve("mining");
        Files.writeString(mining.resolve("zzz.png"), "not an image");
        ImageFolderSource src = new ImageFolderSource(mining);
        src.open();
        assertEquals(3, src.size());
        List<String> names = new ArrayList<>();
        Optional<Frame> f;
        while ((f = src.next()).isPresent()) try (Frame fr = f.get()) { names.add(fr.sourceId()); }
        assertEquals(List.of("000.png", "001.png"), names);
        src.rewind();
        assertTrue(src.next().isPresent());
    }

    @Test
    void sourceSpecParsing(@TempDir Path dir) throws Exception {
        assertInstanceOf(ScreenCaptureSource.class, FrameSources.fromSpec("screen"));
        assertInstanceOf(ScreenCaptureSource.class, FrameSources.fromSpec("screen:0,0,800,600"));
        assertInstanceOf(ImageFolderSource.class, FrameSources.fromSpec("folder:" + dir));
        assertInstanceOf(ImageFolderSource.class, FrameSources.fromSpec(dir.toString()));
        assertInstanceOf(VideoFileSource.class, FrameSources.fromSpec("video:x.mp4"));
        assertThrows(IllegalArgumentException.class, () -> FrameSources.fromSpec("screen:1,2"));
        assertThrows(IllegalArgumentException.class, () -> FrameSources.fromSpec(""));
        assertThrows(CaptureException.class, () -> new ImageFolderSource(dir.resolve("missing")).open());
        assertThrows(CaptureException.class, () -> new ImageFolderSource(dir).open()); // empty
    }

    @Test
    void screenCaptureFailsGracefullyWhenHeadless() {
        assumeTrue(java.awt.GraphicsEnvironment.isHeadless());
        assertThrows(CaptureException.class, () -> new ScreenCaptureSource(null).open());
    }

    @Test
    void videoSourceReplaysRecordedVideo(@TempDir Path dir) throws Exception {
        Path video = dir.resolve("clip.avi");
        VideoWriter w = new VideoWriter(video.toString(), VideoWriter.fourcc('M', 'J', 'P', 'G'), 10, new Size(320, 180));
        assumeTrue(w.isOpened(), "OpenCV build has no video writer backend");
        SyntheticSceneGenerator g = new SyntheticSceneGenerator(320, 180, 1);
        for (int i = 0; i < 5; i++) { Mat m = g.render(Activity.FISHING); w.write(m); m.release(); }
        w.release();
        VideoFileSource src = new VideoFileSource(video);
        src.open();
        int n = 0;
        Optional<Frame> f;
        while ((f = src.next()).isPresent()) try (Frame fr = f.get()) { n++; assertEquals(320, fr.width()); }
        src.close();
        assertEquals(5, n);
        assertThrows(CaptureException.class, () -> new VideoFileSource(dir.resolve("none.mp4")).open());
    }

    @Test
    void frameReleaseIsIdempotentAndGuarded() {
        Frame f = new Frame(0, Instant.now(), new Mat(2, 2, org.opencv.core.CvType.CV_8UC3), "t");
        f.close();
        f.close();
        assertTrue(f.isReleased());
        assertThrows(IllegalStateException.class, f::image);
        assertThrows(IllegalArgumentException.class, () -> new Frame(0, Instant.now(), new Mat(), "t"));
    }

    /** Fake live source that produces frames as fast as asked. */
    static final class CountingSource implements FrameSource {
        final AtomicInteger produced = new AtomicInteger();
        final AtomicInteger failuresLeft;
        final AtomicInteger opens = new AtomicInteger();
        CountingSource(int failures) { failuresLeft = new AtomicInteger(failures); }
        public String id() { return "counting"; }
        public void open() { opens.incrementAndGet(); }
        public Optional<Frame> next() throws CaptureException {
            if (failuresLeft.getAndDecrement() > 0) throw new CaptureException("simulated failure");
            return Optional.of(new Frame(produced.getAndIncrement(), Instant.now(),
                    new Mat(8, 8, org.opencv.core.CvType.CV_8UC3), id()));
        }
        public boolean isFinite() { return false; }
        public void close() {}
    }

    @Test
    void boundedQueueDropsOldestWhenConsumerIsSlow() throws Exception {
        CountingSource src = new CountingSource(0);
        try (CapturePipeline p = new CapturePipeline(src, 3, 0 /* unthrottled */, false, 3, 10)) {
            p.start();
            Thread.sleep(300); // nobody consumes
            assertTrue(p.queueSize() <= 3);
            assertTrue(p.droppedCount() > 0);
            Frame f = p.poll(1, TimeUnit.SECONDS);
            assertNotNull(f);
            assertTrue(f.sequence() > 3, "should be a recent frame, got " + f.sequence());
            f.close();
        }
    }

    @Test
    void pipelineReconnectsAfterTransientFailures() throws Exception {
        CountingSource src = new CountingSource(2);
        try (CapturePipeline p = new CapturePipeline(src, 2, 100, false, 5, 10)) {
            p.start();
            Frame f = p.poll(3, TimeUnit.SECONDS);
            assertNotNull(f, "frames resume after reconnect");
            f.close();
            assertEquals(2, p.errorCount());
            assertTrue(src.opens.get() >= 3);
        }
    }

    @Test
    void pipelineGivesUpAfterMaxReconnects() throws Exception {
        CountingSource src = new CountingSource(Integer.MAX_VALUE);
        try (CapturePipeline p = new CapturePipeline(src, 2, 100, false, 2, 5)) {
            List<String> status = new ArrayList<>();
            p.setStatusListener(status::add);
            p.start();
            long end = System.currentTimeMillis() + 3000;
            while (!p.isDone() && System.currentTimeMillis() < end) Thread.sleep(10);
            assertTrue(p.isDone());
            assertTrue(status.stream().anyMatch(s -> s.startsWith("Capture failed")), status.toString());
        }
    }

    @Test
    void finiteSourceFinishesAndCanLoop(@TempDir Path dir) throws Exception {
        SyntheticSceneGenerator.writeSamples(dir, 2);
        try (CapturePipeline p = new CapturePipeline(new ImageFolderSource(dir.resolve("idle")), 10, 0, false, 1, 1)) {
            p.start();
            int n = 0;
            Frame f;
            while ((f = p.poll(500, TimeUnit.MILLISECONDS)) != null) { f.close(); n++; }
            assertEquals(2, n);
            assertTrue(p.isDone());
        }
        try (CapturePipeline p = new CapturePipeline(new ImageFolderSource(dir.resolve("idle")), 2, 200, true, 1, 1)) {
            p.start();
            int n = 0;
            for (int i = 0; i < 5; i++) { Frame f = p.poll(1, TimeUnit.SECONDS); if (f != null) { f.close(); n++; } }
            assertEquals(5, n, "looping source keeps producing");
        }
        assertTrue(Files.exists(dir.resolve("idle/000.png")));
        assertFalse(Imgcodecs.imread(dir.resolve("idle/000.png").toString()).empty());
    }
}
