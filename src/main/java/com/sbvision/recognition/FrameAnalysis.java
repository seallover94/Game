package com.sbvision.recognition;

import com.sbvision.models.Detection;
import com.sbvision.vision.HudInfo;
import com.sbvision.vision.MotionInfo;
import com.sbvision.vision.TemplateMatcher;
import org.opencv.core.Mat;

import java.time.Instant;
import java.util.List;

/**
 * Everything computed once per frame and shared (read-only) by all recognisers.
 * Owns the analysis Mats; the engine closes it after all recognisers have finished.
 */
public final class FrameAnalysis implements AutoCloseable {
    private final long sequence;
    private final Instant timestamp;
    private final Mat bgr, hsv, gray;
    private final MotionInfo motion;
    private final HudInfo hud;
    private final List<Detection> detections;
    private final List<TemplateMatcher.Match> templateMatches;
    private final boolean modelActive;
    private final java.util.Map<Activity, Double> sceneProbabilities;

    public FrameAnalysis(long sequence, Instant timestamp, Mat bgr, Mat hsv, Mat gray, MotionInfo motion, HudInfo hud,
                         List<Detection> detections, List<TemplateMatcher.Match> templateMatches, boolean modelActive) {
        this(sequence, timestamp, bgr, hsv, gray, motion, hud, detections, templateMatches, modelActive, java.util.Map.of());
    }

    public FrameAnalysis(long sequence, Instant timestamp, Mat bgr, Mat hsv, Mat gray, MotionInfo motion, HudInfo hud,
                         List<Detection> detections, List<TemplateMatcher.Match> templateMatches, boolean modelActive,
                         java.util.Map<Activity, Double> sceneProbabilities) {
        this.sequence = sequence;
        this.timestamp = timestamp;
        this.bgr = bgr;
        this.hsv = hsv;
        this.gray = gray;
        this.motion = motion;
        this.hud = hud;
        this.detections = List.copyOf(detections);
        this.templateMatches = List.copyOf(templateMatches);
        this.modelActive = modelActive;
        this.sceneProbabilities = java.util.Map.copyOf(sceneProbabilities);
    }

    /** Scene-classifier probabilities; empty when no classifier is loaded. */
    public java.util.Map<Activity, Double> sceneProbabilities() { return sceneProbabilities; }

    public long sequence() { return sequence; }
    public Instant timestamp() { return timestamp; }
    public Mat bgr() { return bgr; }
    public Mat hsv() { return hsv; }
    public Mat gray() { return gray; }
    public int width() { return bgr.cols(); }
    public int height() { return bgr.rows(); }
    public double area() { return (double) bgr.cols() * bgr.rows(); }
    public MotionInfo motion() { return motion; }
    public HudInfo hud() { return hud; }
    public List<Detection> detections() { return detections; }
    public List<TemplateMatcher.Match> templateMatches() { return templateMatches; }
    public boolean modelActive() { return modelActive; }

    @Override
    public void close() {
        bgr.release();
        hsv.release();
        gray.release();
    }
}
