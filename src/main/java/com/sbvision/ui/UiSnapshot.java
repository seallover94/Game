package com.sbvision.ui;

import com.sbvision.analytics.PerformanceTracker;
import com.sbvision.analytics.SystemMonitor;
import com.sbvision.models.ModelStatus;
import com.sbvision.recognition.RecognitionResult;

/** Immutable bundle of everything the pages render on one UI tick. */
public record UiSnapshot(RecognitionResult result, boolean newResult, PerformanceTracker.Snapshot perf,
                         SystemMonitor.Usage usage, ModelStatus model, String captureStatus,
                         long captured, long dropped, int queueSize) {}
