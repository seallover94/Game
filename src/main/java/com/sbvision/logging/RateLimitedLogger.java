package com.sbvision.logging;

import org.slf4j.Logger;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Wraps a logger so that a recurring message (e.g. a per-frame error) is logged at most once per
 * interval, with a count of suppressed repetitions. Prevents log flooding at high frame rates.
 */
public final class RateLimitedLogger {
    private final Logger delegate;
    private final long intervalMillis;
    private final ConcurrentHashMap<String, long[]> state = new ConcurrentHashMap<>();
    private final AtomicLong suppressedTotal = new AtomicLong();

    public RateLimitedLogger(Logger delegate, long intervalMillis) {
        this.delegate = delegate;
        this.intervalMillis = intervalMillis;
    }

    public void warn(String key, String message, Throwable t) {
        long now = System.currentTimeMillis();
        long[] s = state.computeIfAbsent(key, k -> new long[]{0, 0});
        synchronized (s) {
            if (now - s[0] >= intervalMillis) {
                long suppressed = s[1];
                s[0] = now;
                s[1] = 0;
                if (suppressed > 0) message = message + " (" + suppressed + " similar messages suppressed)";
                if (t != null) delegate.warn(message, t); else delegate.warn(message);
            } else {
                s[1]++;
                suppressedTotal.incrementAndGet();
            }
        }
    }

    public long suppressedTotal() { return suppressedTotal.get(); }
}
