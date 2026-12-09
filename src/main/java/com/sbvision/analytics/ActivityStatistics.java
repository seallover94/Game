package com.sbvision.analytics;

import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.recognition.VisionEvent;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * In-memory statistics for the current run: time per activity, sessions (contiguous periods),
 * event counts and a bounded history. Thread-safe.
 */
public final class ActivityStatistics {
    public record Session(Activity activity, Instant start, Instant end, double avgConfidence, int frames) {
        public Duration duration() { return Duration.between(start, end); }
    }

    private final Map<Activity, Long> millisPerActivity = new EnumMap<>(Activity.class);
    private final Map<String, Long> eventCounts = new TreeMap<>();
    private final Map<String, Long> objectCounts = new TreeMap<>();
    private final Deque<Session> sessions = new ArrayDeque<>();
    private final int maxSessions;
    private Activity current;
    private Instant currentStart, lastTs;
    private double confSum;
    private int frames;

    public ActivityStatistics(int maxSessions) { this.maxSessions = maxSessions; }

    /** Returns the session that just closed, if the activity changed. */
    public synchronized Session record(RecognitionResult r) {
        Instant ts = r.timestamp();
        Session closed = null;
        if (lastTs != null && current != null) {
            long dt = Math.max(0, Math.min(5000, Duration.between(lastTs, ts).toMillis())); // cap gaps
            millisPerActivity.merge(current, dt, Long::sum);
        }
        Activity a = r.state().activity();
        if (current != a) {
            closed = closeSession(lastTs != null ? lastTs : ts);
            current = a;
            currentStart = ts;
            confSum = 0;
            frames = 0;
        }
        confSum += r.state().confidence();
        frames++;
        lastTs = ts;
        for (VisionEvent e : r.events()) eventCounts.merge(e.type(), 1L, Long::sum);
        r.objects().forEach(o -> objectCounts.merge(o.label(), 1L, Long::sum));
        return closed;
    }

    private Session closeSession(Instant end) {
        if (current == null || frames == 0) return null;
        Session s = new Session(current, currentStart, end, confSum / frames, frames);
        sessions.addFirst(s);
        while (sessions.size() > maxSessions) sessions.removeLast();
        return s;
    }

    public synchronized Map<Activity, Long> millisPerActivity() { return new EnumMap<>(millisPerActivity); }
    public synchronized Map<String, Long> eventCounts() { return new TreeMap<>(eventCounts); }
    public synchronized Map<String, Long> objectCounts() { return new TreeMap<>(objectCounts); }
    public synchronized List<Session> recentSessions() { return Collections.unmodifiableList(new ArrayList<>(sessions)); }
    public synchronized Activity currentActivity() { return current; }

    public synchronized void reset() {
        millisPerActivity.clear();
        eventCounts.clear();
        objectCounts.clear();
        sessions.clear();
        current = null;
        lastTs = currentStart = null;
        frames = 0;
        confSum = 0;
    }
}
