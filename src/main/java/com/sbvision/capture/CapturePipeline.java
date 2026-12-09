package com.sbvision.capture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Producer side of the pipeline: grabs frames at a target rate on its own thread and offers them
 * to a bounded queue. When consumers fall behind the OLDEST queued frame is dropped (and released),
 * so latency stays bounded and the app never builds up an unbounded backlog.
 * Capture failures trigger reconnect attempts with linear backoff.
 */
public final class CapturePipeline implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(CapturePipeline.class);

    private final FrameSource source;
    private final BlockingQueue<Frame> queue;
    private final long frameIntervalNanos;
    private final boolean loop;
    private final int maxReconnects;
    private final long backoffMillis;
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicBoolean finished = new AtomicBoolean();
    private final AtomicLong captured = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong errors = new AtomicLong();
    private volatile Consumer<String> statusListener = s -> {};
    private Thread thread;

    public CapturePipeline(FrameSource source, int capacity, double targetFps, boolean loop,
                           int maxReconnects, long backoffMillis) {
        this.source = source;
        this.queue = new ArrayBlockingQueue<>(Math.max(1, capacity));
        this.frameIntervalNanos = targetFps <= 0 ? 0 : (long) (1_000_000_000L / targetFps);
        this.loop = loop;
        this.maxReconnects = maxReconnects;
        this.backoffMillis = backoffMillis;
    }

    public void setStatusListener(Consumer<String> l) { statusListener = l == null ? s -> {} : l; }

    /** Opens the source synchronously (so errors surface to the caller) then starts the capture thread. */
    public synchronized void start() throws CaptureException {
        if (running.get()) return;
        source.open();
        running.set(true);
        finished.set(false);
        thread = Thread.ofPlatform().name("capture").daemon(true).start(this::runLoop);
    }

    private void runLoop() {
        int consecutiveFailures = 0;
        long next = System.nanoTime();
        try {
            while (running.get()) {
                try {
                    var f = source.next();
                    if (f.isEmpty()) {
                        if (source.isFinite() && loop) { source.rewind(); continue; }
                        LOG.info("Source {} exhausted after {} frames", source.id(), captured.get());
                        statusListener.accept("Source finished");
                        break;
                    }
                    consecutiveFailures = 0;
                    captured.incrementAndGet();
                    offerDroppingOldest(f.get());
                } catch (CaptureException e) {
                    errors.incrementAndGet();
                    consecutiveFailures++;
                    if (consecutiveFailures > maxReconnects) {
                        LOG.error("Capture failed {} times in a row, giving up: {}", consecutiveFailures, e.getMessage());
                        statusListener.accept("Capture failed: " + e.getMessage());
                        break;
                    }
                    LOG.warn("Capture error ({}), reconnect attempt {}/{}", e.getMessage(), consecutiveFailures, maxReconnects);
                    statusListener.accept("Reconnecting capture (" + consecutiveFailures + ")");
                    sleepMillis(backoffMillis * consecutiveFailures);
                    reopenQuietly();
                } catch (RuntimeException e) {
                    errors.incrementAndGet();
                    LOG.error("Unexpected capture error", e);
                    sleepMillis(backoffMillis);
                }
                if (frameIntervalNanos > 0) {
                    next += frameIntervalNanos;
                    long wait = next - System.nanoTime();
                    if (wait > 0) {
                        TimeUnit.NANOSECONDS.sleep(wait);
                    } else {
                        next = System.nanoTime(); // fell behind: do not try to catch up in a burst
                    }
                }
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } finally {
            finished.set(true);
            running.set(false);
        }
    }

    private void offerDroppingOldest(Frame f) {
        while (!queue.offer(f)) {
            Frame old = queue.poll();
            if (old != null) {
                old.close();
                dropped.incrementAndGet();
            }
        }
    }

    private void reopenQuietly() {
        try {
            source.close();
            source.open();
        } catch (CaptureException | RuntimeException e) {
            LOG.debug("Reopen failed: {}", e.getMessage());
        }
    }

    private static void sleepMillis(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    /** Takes the next frame, waiting up to the timeout. Returns null on timeout. */
    public Frame poll(long timeout, TimeUnit unit) throws InterruptedException {
        return queue.poll(timeout, unit);
    }

    public boolean isRunning() { return running.get(); }
    /** True once the capture thread has ended and the queue is drained. */
    public boolean isDone() { return finished.get() && queue.isEmpty(); }
    public long capturedCount() { return captured.get(); }
    public long droppedCount() { return dropped.get(); }
    public long errorCount() { return errors.get(); }
    public int queueSize() { return queue.size(); }
    public String sourceId() { return source.id(); }

    @Override
    public synchronized void close() {
        running.set(false);
        if (thread != null) {
            thread.interrupt();
            try { thread.join(2000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        Frame f;
        while ((f = queue.poll()) != null) f.close();
        source.close();
    }
}
