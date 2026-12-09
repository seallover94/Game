package com.sbvision.models;

import com.sbvision.recognition.Activity;
import org.opencv.core.Mat;

import java.util.Map;

/** Whole-frame activity classifier (e.g. a YOLOv8-cls model trained on activity-labelled screenshots). */
public interface SceneClassifier extends AutoCloseable {
    /** Probability per activity (MINING, FISHING, FARMING, IDLE). Thread-safe. */
    Map<Activity, Double> classify(Mat bgr);

    boolean isReady();

    String description();

    @Override
    void close();

    SceneClassifier NONE = new SceneClassifier() {
        @Override public Map<Activity, Double> classify(Mat bgr) { return Map.of(); }
        @Override public boolean isReady() { return false; }
        @Override public String description() { return "No scene classifier loaded"; }
        @Override public void close() {}
    };
}
