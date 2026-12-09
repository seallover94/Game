package com.sbvision.recognition;

/**
 * A recogniser for one activity. Implementations may keep per-stream state between frames
 * (the engine calls each instance from at most one thread at a time, in frame order).
 */
public interface ActivityRecognizer {
    Activity activity();

    ActivityEvidence analyze(FrameAnalysis frame);

    /** Clears temporal state (e.g. when the source changes). */
    default void reset() {}
}
