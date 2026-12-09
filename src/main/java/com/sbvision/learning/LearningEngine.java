package com.sbvision.learning;

import com.sbvision.memory.MemoryStore;
import com.sbvision.memory.StrategyOutcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Learning system: compares predicted vs actual results, identifies inefficiencies,
 * and adjusts strategy confidence scores over time.
 */
public final class LearningEngine {
    private static final Logger LOG = LoggerFactory.getLogger(LearningEngine.class);

    private final MemoryStore memory;
    private final Map<String, PerformanceRecord> records = new ConcurrentHashMap<>();
    private final Deque<LearningEvent> events = new ArrayDeque<>();
    private static final int MAX_EVENTS = 200;

    public LearningEngine(MemoryStore memory) {
        this.memory = Objects.requireNonNull(memory);
    }

    public void recordPrediction(String strategyName, double predictedCph) {
        records.computeIfAbsent(strategyName, k -> new PerformanceRecord()).addPrediction(predictedCph);
    }

    public void recordActual(String strategyName, double actualCph) {
        PerformanceRecord rec = records.computeIfAbsent(strategyName, k -> new PerformanceRecord());
        rec.addActual(actualCph);

        double prediction = rec.lastPrediction();
        if (prediction > 0) {
            double accuracy = actualCph / prediction;
            String assessment;
            if (accuracy > 1.1) assessment = "OUTPERFORMED (actual > predicted by " + pct(accuracy - 1) + ")";
            else if (accuracy < 0.9) assessment = "UNDERPERFORMED (actual < predicted by " + pct(1 - accuracy) + ")";
            else assessment = "ON TARGET";

            LearningEvent event = new LearningEvent(Instant.now(), strategyName,
                    prediction, actualCph, accuracy, assessment);
            addEvent(event);
            LOG.info("Learning: {} - predicted {}, actual {} cph -> {}",
                    strategyName, String.format("%.0f", prediction), String.format("%.0f", actualCph), assessment);
        }
    }

    public double confidenceAdjustment(String strategyName) {
        PerformanceRecord rec = records.get(strategyName);
        if (rec == null || rec.samples() < 3) return 1.0;
        double avgAccuracy = rec.averageAccuracy();
        return Math.max(0.5, Math.min(1.5, avgAccuracy));
    }

    public Optional<String> identifyInefficiency(String strategyName) {
        PerformanceRecord rec = records.get(strategyName);
        if (rec == null || rec.samples() < 5) return Optional.empty();
        double accuracy = rec.averageAccuracy();
        if (accuracy < 0.7) {
            return Optional.of(strategyName + " consistently underperforms predictions by " + pct(1 - accuracy)
                    + ". Consider reducing its priority or investigating blockers.");
        }
        if (accuracy > 1.3) {
            return Optional.of(strategyName + " outperforms predictions by " + pct(accuracy - 1)
                    + ". Increase its estimated rate.");
        }
        return Optional.empty();
    }

    public Map<String, Double> allConfidenceAdjustments() {
        Map<String, Double> result = new LinkedHashMap<>();
        records.forEach((name, rec) -> {
            if (rec.samples() >= 3) result.put(name, confidenceAdjustment(name));
        });
        return result;
    }

    public List<LearningEvent> recentEvents(int limit) {
        synchronized (events) {
            return events.stream().limit(limit).toList();
        }
    }

    public int totalSamples() {
        return records.values().stream().mapToInt(PerformanceRecord::samples).sum();
    }

    private void addEvent(LearningEvent event) {
        synchronized (events) {
            events.addFirst(event);
            while (events.size() > MAX_EVENTS) events.removeLast();
        }
    }

    private static String pct(double v) { return String.format("%.0f%%", v * 100); }

    public record LearningEvent(Instant timestamp, String strategyName,
                                 double predicted, double actual, double accuracy, String assessment) {}

    static final class PerformanceRecord {
        private final List<Double> predictions = new ArrayList<>();
        private final List<Double> actuals = new ArrayList<>();

        synchronized void addPrediction(double v) { predictions.add(v); }
        synchronized void addActual(double v) { actuals.add(v); }

        synchronized double lastPrediction() {
            return predictions.isEmpty() ? 0 : predictions.getLast();
        }

        synchronized int samples() { return actuals.size(); }

        synchronized double averageAccuracy() {
            if (predictions.isEmpty() || actuals.isEmpty()) return 1.0;
            int count = Math.min(predictions.size(), actuals.size());
            double sum = 0;
            for (int i = 0; i < count; i++) {
                double pred = predictions.get(predictions.size() - count + i);
                double act = actuals.get(actuals.size() - count + i);
                sum += pred > 0 ? act / pred : 1.0;
            }
            return sum / count;
        }
    }
}
