package com.sbvision.activities;

import com.sbvision.models.Detection;
import com.sbvision.models.LabelTaxonomy;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.ActivityEvidence;
import com.sbvision.recognition.ActivityRecognizer;
import com.sbvision.recognition.ConfidenceScorer;
import com.sbvision.recognition.FrameAnalysis;
import com.sbvision.recognition.ObjectSource;
import com.sbvision.recognition.RecognizedObject;
import com.sbvision.recognition.VisionEvent;
import com.sbvision.vision.ColorProfiles;
import com.sbvision.vision.TemplateMatcher;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shared plumbing for activity recognisers: gathers model detections and template matches that
 * belong to this activity, and fuses the heuristic score with model evidence.
 * <p>
 * Fusion: final = noisyOr(heuristic, model, template). With no trained model the model term is 0
 * and the heuristic alone decides, which is reflected in lower achievable confidence.
 */
public abstract class AbstractActivityRecognizer implements ActivityRecognizer {
    protected final ColorProfiles colors;

    private volatile double sceneWeight = 0.6;

    protected AbstractActivityRecognizer(ColorProfiles colors) { this.colors = colors; }

    /** Weight of the scene classifier in the final score when one is loaded (0..1). */
    public void setSceneWeight(double w) { sceneWeight = Math.max(0, Math.min(1, w)); }

    /** Heuristic features for this frame. */
    protected abstract Map<String, Double> features(FrameAnalysis f, List<RecognizedObject> objects, List<VisionEvent> events);

    /** Feature weights (negative = penalty). */
    protected abstract Map<String, Double> weights();

    protected double midpoint() { return 0.35; }
    protected double steepness() { return 7.0; }

    @Override
    public final ActivityEvidence analyze(FrameAnalysis f) {
        List<RecognizedObject> objects = new ArrayList<>();
        List<VisionEvent> events = new ArrayList<>();
        Map<String, Double> feats = new LinkedHashMap<>(features(f, objects, events));
        double heuristic = ConfidenceScorer.score(feats, weights(), midpoint(), steepness());

        double model = modelEvidence(f, objects);
        double template = templateEvidence(f, objects, events);
        feats.put("heuristic_score", heuristic);
        if (f.modelActive()) feats.put("model_score", model);
        if (template > 0) feats.put("template_score", template);
        double score = ConfidenceScorer.noisyOr(heuristic, model, template);
        if (!f.sceneProbabilities().isEmpty()) {
            // A trained scene classifier is the most reliable signal available: blend it in, so it can
            // also LOWER scores where the colour heuristics fire on the wrong scene.
            double p = f.sceneProbabilities().getOrDefault(activity(), 0.0);
            feats.put("scene_classifier", p);
            score = sceneWeight * p + (1 - sceneWeight) * score;
        }
        return new ActivityEvidence(activity(), score, feats, List.copyOf(objects), List.copyOf(events),
                summarize(feats, score));
    }

    /** Noisy-OR of the top-3 detection confidences for labels mapped to this activity. */
    private double modelEvidence(FrameAnalysis f, List<RecognizedObject> objects) {
        List<Detection> mine = f.detections().stream()
                .filter(d -> LabelTaxonomy.activityOf(d.label()).orElse(null) == activity())
                .sorted(Comparator.comparingDouble(Detection::confidence).reversed())
                .toList();
        for (Detection d : mine) {
            objects.add(new RecognizedObject(d.label(), activity(), d.confidence(), d.box(), ObjectSource.MODEL));
        }
        return ConfidenceScorer.noisyOr(mine.stream().limit(3).mapToDouble(Detection::confidence).toArray());
    }

    private double templateEvidence(FrameAnalysis f, List<RecognizedObject> objects, List<VisionEvent> events) {
        String group = activity().name().toLowerCase(Locale.ROOT);
        double best = 0;
        for (TemplateMatcher.Match m : f.templateMatches()) {
            if (!m.group().equals(group)) continue;
            objects.add(new RecognizedObject(m.label(), activity(), m.score(), m.box(), ObjectSource.TEMPLATE));
            onTemplateMatch(m, events, f);
            best = Math.max(best, m.score());
        }
        // A matched indicator is strong but not conclusive evidence.
        return best * 0.8;
    }

    /** Hook for recognisers to turn specific template matches into events. */
    protected void onTemplateMatch(TemplateMatcher.Match m, List<VisionEvent> events, FrameAnalysis f) {}

    protected VisionEvent event(String type, double conf, String detail, FrameAnalysis f) {
        return new VisionEvent(type, activity(), conf, detail, f.timestamp());
    }

    private static String summarize(Map<String, Double> feats, double score) {
        StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, "score=%.2f", score));
        feats.forEach((k, v) -> sb.append(String.format(Locale.ROOT, " %s=%.2f", k, v)));
        return sb.toString();
    }

    /** Exponential moving average helper. */
    protected static double ema(double prev, double value, double alpha) { return prev + alpha * (value - prev); }
}
