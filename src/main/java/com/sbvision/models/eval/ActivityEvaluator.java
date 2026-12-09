package com.sbvision.models.eval;

import com.sbvision.config.AppConfig;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionResult;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Activity-level evaluation: confusion matrix, accuracy and per-class precision/recall of the
 * single-frame decision rule (same thresholds as the temporal classifier, without smoothing,
 * so it measures the recognisers themselves). Misclassified frames are recorded.
 */
public final class ActivityEvaluator {
    public record Misclassified(long imageId, Activity expected, Activity predicted, double confidence) {}
    public record ClassMetrics(Activity activity, int support, double precision, double recall, double f1) {}
    public record Report(int[][] confusion, double accuracy, Map<Activity, ClassMetrics> perClass,
                         List<Misclassified> errors, int total) {
        public int count(Activity expected, Activity predicted) { return confusion[expected.ordinal()][predicted.ordinal()]; }
    }

    private final AppConfig.Classifier cfg;
    private final int[][] confusion = new int[Activity.values().length][Activity.values().length];
    private final List<Misclassified> errors = new ArrayList<>();
    private int total, correct;

    public ActivityEvaluator(AppConfig.Classifier cfg) { this.cfg = cfg; }

    /** Applies the classifier thresholds to a single frame's scores. */
    public static Activity decide(Map<Activity, Double> scores, AppConfig.Classifier cfg) {
        Activity best = null;
        double b = -1, second = -1;
        for (Activity a : Activity.RECOGNISED) {
            double s = scores.getOrDefault(a, 0.0);
            if (s > b) { second = b; b = s; best = a; } else if (s > second) second = s;
        }
        if (b >= cfg.minConfidence && b - second >= cfg.ambiguityMargin) return best;
        if (b < cfg.idleThreshold) return Activity.IDLE;
        return Activity.UNKNOWN;
    }

    public Activity add(long imageId, Activity expected, RecognitionResult r) {
        Map<Activity, Double> scores = new EnumMap<>(Activity.class);
        for (Activity a : Activity.RECOGNISED) scores.put(a, r.frameScore(a));
        Activity predicted = decide(scores, cfg);
        add(imageId, expected, predicted, predicted.isRecognisedActivity() ? scores.get(predicted) : 0);
        return predicted;
    }

    public void add(long imageId, Activity expected, Activity predicted, double confidence) {
        confusion[expected.ordinal()][predicted.ordinal()]++;
        total++;
        if (expected == predicted) correct++;
        else errors.add(new Misclassified(imageId, expected, predicted, confidence));
    }

    public Report report() {
        Map<Activity, ClassMetrics> per = new EnumMap<>(Activity.class);
        for (Activity a : Activity.values()) {
            int tp = confusion[a.ordinal()][a.ordinal()], support = 0, predicted = 0;
            for (Activity o : Activity.values()) {
                support += confusion[a.ordinal()][o.ordinal()];
                predicted += confusion[o.ordinal()][a.ordinal()];
            }
            if (support == 0 && predicted == 0) continue;
            double p = predicted == 0 ? 0 : (double) tp / predicted, r = support == 0 ? 0 : (double) tp / support;
            per.put(a, new ClassMetrics(a, support, p, r, p + r == 0 ? 0 : 2 * p * r / (p + r)));
        }
        int[][] copy = new int[confusion.length][];
        for (int i = 0; i < confusion.length; i++) copy[i] = confusion[i].clone();
        return new Report(copy, total == 0 ? 0 : (double) correct / total, per, List.copyOf(errors), total);
    }

    public static String format(Report r) {
        StringBuilder sb = new StringBuilder(String.format("Accuracy: %.3f over %d frames%n", r.accuracy(), r.total()));
        sb.append(String.format("%-10s", "exp\\pred"));
        for (Activity a : Activity.values()) sb.append(String.format("%9s", a));
        sb.append('\n');
        for (Activity e : Activity.values()) {
            sb.append(String.format("%-10s", e));
            for (Activity p : Activity.values()) sb.append(String.format("%9d", r.count(e, p)));
            sb.append('\n');
        }
        r.perClass().values().forEach(m -> sb.append(String.format("%-8s support=%d precision=%.3f recall=%.3f f1=%.3f%n",
                m.activity(), m.support(), m.precision(), m.recall(), m.f1())));
        return sb.toString();
    }
}
