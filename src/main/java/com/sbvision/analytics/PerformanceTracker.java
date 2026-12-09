package com.sbvision.analytics;

import java.util.Arrays;

/**
 * Rolling processing-time and throughput statistics. Thread-safe (synchronised; contention is
 * one writer at frame rate plus an occasional UI reader).
 */
public final class PerformanceTracker {
    public record Snapshot(double fps, double avgMillis, double p95Millis, double maxMillis,
                           long processed, long errors, long slowFrames) {}

    private final double[] durations;
    private final long[] timestamps;
    private int count, next;
    private long processed, errors, slow;
    private final long slowThresholdMillis;

    public PerformanceTracker(int window, long slowThresholdMillis) {
        this.durations = new double[window];
        this.timestamps = new long[window];
        this.slowThresholdMillis = slowThresholdMillis;
    }

    public synchronized void record(double millis, long nowNanos) {
        durations[next] = millis;
        timestamps[next] = nowNanos;
        next = (next + 1) % durations.length;
        if (count < durations.length) count++;
        processed++;
        if (millis > slowThresholdMillis) slow++;
    }

    public void record(double millis) { record(millis, System.nanoTime()); }

    public synchronized void recordError() { errors++; }

    public synchronized Snapshot snapshot() {
        if (count == 0) return new Snapshot(0, 0, 0, 0, processed, errors, slow);
        double[] d = Arrays.copyOf(count == durations.length ? durations : Arrays.copyOf(durations, count), count);
        double sum = 0, max = 0;
        for (double v : d) { sum += v; max = Math.max(max, v); }
        Arrays.sort(d);
        double p95 = d[Math.min(count - 1, (int) Math.ceil(count * 0.95) - 1)];
        int oldest = count == durations.length ? next : 0;
        int newest = (next - 1 + durations.length) % durations.length;
        double spanSec = (timestamps[newest] - timestamps[oldest]) / 1e9;
        double fps = count > 1 && spanSec > 0 ? (count - 1) / spanSec : 0;
        return new Snapshot(fps, sum / count, p95, max, processed, errors, slow);
    }
}
