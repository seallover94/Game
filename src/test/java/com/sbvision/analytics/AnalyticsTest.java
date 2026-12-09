package com.sbvision.analytics;

import com.sbvision.recognition.Activity;
import com.sbvision.recognition.VisionEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static com.sbvision.database.DatabaseTest.result;
import static org.junit.jupiter.api.Assertions.*;

class AnalyticsTest {
    @Test
    void performanceTrackerComputesFpsAndPercentiles() {
        PerformanceTracker t = new PerformanceTracker(100, 50);
        for (int i = 1; i <= 100; i++) t.record(i, i * 100_000_000L); // 10 fps, 1..100 ms
        var s = t.snapshot();
        assertEquals(10.0, s.fps(), 1e-6);
        assertEquals(50.5, s.avgMillis(), 1e-9);
        assertEquals(95, s.p95Millis(), 1e-9);
        assertEquals(100, s.maxMillis(), 1e-9);
        assertEquals(50, s.slowFrames());
        t.recordError();
        assertEquals(1, t.snapshot().errors());
        assertEquals(0, new PerformanceTracker(5, 1).snapshot().fps());
    }

    @Test
    void statisticsTrackTimeSessionsAndEvents() {
        ActivityStatistics st = new ActivityStatistics(10);
        Instant t = Instant.parse("2026-01-01T00:00:00Z");
        VisionEvent e = new VisionEvent("CROP_HARVESTED", Activity.FARMING, 0.8, "", t);
        assertNull(st.record(result(0, Activity.FARMING, 0.9, t, List.of(e))));
        st.record(result(1, Activity.FARMING, 0.7, t.plusSeconds(1), List.of(e)));
        ActivityStatistics.Session s = st.record(result(2, Activity.IDLE, 0.9, t.plusSeconds(2), List.of()));
        assertNotNull(s);
        assertEquals(Activity.FARMING, s.activity());
        assertEquals(0.8, s.avgConfidence(), 1e-9);
        assertEquals(2000, st.millisPerActivity().get(Activity.FARMING));
        assertEquals(2L, st.eventCounts().get("CROP_HARVESTED"));
        st.record(result(3, Activity.IDLE, 0.9, t.plusSeconds(100), List.of()));
        assertEquals(5000, st.millisPerActivity().get(Activity.IDLE), "gaps are capped");
        st.reset();
        assertTrue(st.millisPerActivity().isEmpty());
    }

    @Test
    void systemMonitorReportsMemory() {
        var u = new SystemMonitor().sample();
        assertTrue(u.heapMaxMb() > 0);
        assertTrue(u.heapUsedMb() >= 0);
    }
}
