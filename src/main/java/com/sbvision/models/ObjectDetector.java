package com.sbvision.models;

import org.opencv.core.Mat;

import java.util.List;

/** Object detector abstraction so the recognition engine works with or without a trained model. */
public interface ObjectDetector extends AutoCloseable {
    /** Detects objects in a BGR image. Must be thread-safe. */
    List<Detection> detect(Mat bgr);

    boolean isReady();

    List<String> labels();

    String description();

    @Override
    void close();

    /** Detector used when no model is installed: returns nothing and says so. */
    ObjectDetector NONE = new ObjectDetector() {
        @Override public List<Detection> detect(Mat bgr) { return List.of(); }
        @Override public boolean isReady() { return false; }
        @Override public List<String> labels() { return List.of(); }
        @Override public String description() { return "No model loaded (heuristic recognition only)"; }
        @Override public void close() {}
    };
}
