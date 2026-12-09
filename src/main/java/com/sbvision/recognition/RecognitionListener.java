package com.sbvision.recognition;

/** Receives results on the processing thread. Implementations must be fast and must not block. */
@FunctionalInterface
public interface RecognitionListener {
    void onResult(RecognitionResult result);
}
