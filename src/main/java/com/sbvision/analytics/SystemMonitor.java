package com.sbvision.analytics;

import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;

/** Process CPU and JVM memory usage for the dashboard. */
public final class SystemMonitor {
    public record Usage(double processCpuPercent, double systemCpuPercent, long heapUsedMb, long heapMaxMb, int threads) {}

    private final OperatingSystemMXBean os = ManagementFactory.getOperatingSystemMXBean();

    public Usage sample() {
        double proc = -1, sys = -1;
        if (os instanceof com.sun.management.OperatingSystemMXBean sun) {
            proc = sun.getProcessCpuLoad() * 100;
            sys = sun.getCpuLoad() * 100;
        }
        Runtime rt = Runtime.getRuntime();
        long used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        return new Usage(proc, sys, used, rt.maxMemory() / (1024 * 1024), Thread.activeCount());
    }
}
