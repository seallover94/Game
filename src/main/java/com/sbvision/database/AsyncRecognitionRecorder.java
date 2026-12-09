package com.sbvision.database;

import com.sbvision.analytics.ActivityStatistics;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionListener;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.recognition.VisionEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Listener that persists results without ever blocking the recognition thread: results are
 * sampled (every N frames + every state change + all frames with events), put on a bounded queue
 * (dropped if full) and written in batches by a background thread.
 */
public final class AsyncRecognitionRecorder implements RecognitionListener, AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AsyncRecognitionRecorder.class);
    private final RecognitionRepository repo;
    private final ActivityStatistics stats;
    private final int everyN;
    private final BlockingQueue<Object> queue = new ArrayBlockingQueue<>(2048);
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final AtomicLong dropped = new AtomicLong(), written = new AtomicLong();
    private final Thread writer;
    private long counter;
    private Activity lastActivity;

    public AsyncRecognitionRecorder(RecognitionRepository repo, ActivityStatistics stats, int everyN) {
        this.repo = repo;
        this.stats = stats;
        this.everyN = Math.max(1, everyN);
        this.writer = Thread.ofPlatform().name("db-writer").daemon(true).start(this::drainLoop);
    }

    private String lastArea;

    @Override
    public void onResult(RecognitionResult r) {
        ActivityStatistics.Session closed = stats.record(r);
        if (closed != null) offer(closed);
        String area = r.location() == null ? null : r.location().area();
        boolean changed = r.state().activity() != lastActivity || !java.util.Objects.equals(area, lastArea);
        lastActivity = r.state().activity();
        lastArea = area;
        if (changed || !r.events().isEmpty() || counter++ % everyN == 0) offer(r);
    }

    private void offer(Object o) {
        if (!queue.offer(o)) dropped.incrementAndGet();
    }

    private void drainLoop() {
        List<Object> batch = new ArrayList<>();
        while (running.get() || !queue.isEmpty()) {
            try {
                Object first = queue.poll(250, TimeUnit.MILLISECONDS);
                if (first == null) continue;
                batch.add(first);
                queue.drainTo(batch, 255);
                write(batch);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (RuntimeException e) {
                LOG.error("Failed to persist {} records: {}", batch.size(), e.getMessage());
            } finally {
                batch.clear();
            }
        }
    }

    private void write(List<Object> batch) {
        List<RecognitionResult> results = new ArrayList<>();
        List<RecognitionRepository.LocatedEvent> events = new ArrayList<>();
        for (Object o : batch) {
            if (o instanceof RecognitionResult r) {
                results.add(r);
                for (VisionEvent e : r.events()) events.add(new RecognitionRepository.LocatedEvent(e, r.location()));
            } else if (o instanceof ActivityStatistics.Session s) {
                repo.insertSession(s);
            }
        }
        repo.insertBatch(results);
        repo.insertLocatedEvents(events);
        written.addAndGet(results.size());
    }

    /** Blocks until the queue is empty or the timeout passes (used by tests / shutdown). */
    public boolean flush(long timeoutMillis) {
        long end = System.currentTimeMillis() + timeoutMillis;
        while (!queue.isEmpty() && System.currentTimeMillis() < end) {
            try { Thread.sleep(20); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        }
        try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        return queue.isEmpty();
    }

    public long droppedCount() { return dropped.get(); }
    public long writtenCount() { return written.get(); }

    @Override
    public void close() {
        running.set(false);
        try { writer.join(5000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
