package com.sbvision.recognition;

import com.sbvision.config.AppConfig;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;

/**
 * Combines per-frame activity scores over a sliding window into a stable state.
 * <ul>
 *   <li>Linearly weighted moving average (recent frames count more).</li>
 *   <li>Minimum confidence + best-vs-second margin: otherwise UNKNOWN (ambiguous).</li>
 *   <li>Everything low and little motion =&gt; IDLE.</li>
 *   <li>Hysteresis: a different candidate must win {@code switchFrames} frames in a row before the state changes.</li>
 * </ul>
 * Not thread-safe; owned by the engine's processing thread.
 */
public final class TemporalActivityClassifier {
    private record Sample(Map<Activity, Double> scores, double motion) {}

    private final AppConfig.Classifier cfg;
    private final Deque<Sample> window = new ArrayDeque<>();
    private ActivityState state = ActivityState.initial();
    private Activity pending;
    private int pendingCount;

    public TemporalActivityClassifier(AppConfig.Classifier cfg) { this.cfg = cfg; }

    public ActivityState update(Map<Activity, Double> frameScores, double motion) {
        window.addLast(new Sample(new EnumMap<>(frameScores), motion));
        while (window.size() > cfg.windowSize) window.removeFirst();

        Map<Activity, Double> smoothed = new EnumMap<>(Activity.class);
        double weightSum = 0, motionAvg = 0;
        int i = 1;
        for (Sample s : window) {
            for (Activity a : Activity.RECOGNISED) smoothed.merge(a, i * s.scores().getOrDefault(a, 0.0), Double::sum);
            motionAvg += i * s.motion();
            weightSum += i++;
        }
        for (Activity a : Activity.RECOGNISED) smoothed.put(a, smoothed.getOrDefault(a, 0.0) / weightSum);
        motionAvg /= weightSum;

        Activity best = null, second = null;
        for (Activity a : Activity.RECOGNISED) {
            if (best == null || smoothed.get(a) > smoothed.get(best)) { second = best; best = a; }
            else if (second == null || smoothed.get(a) > smoothed.get(second)) second = a;
        }
        double bestScore = smoothed.get(best), secondScore = smoothed.get(second);

        Activity candidate;
        double candidateConf;
        boolean ambiguous = false;
        String reason;
        if (bestScore >= cfg.minConfidence && bestScore - secondScore >= cfg.ambiguityMargin) {
            candidate = best;
            candidateConf = bestScore;
            reason = String.format("%s %.2f > %s %.2f", best, bestScore, second, secondScore);
        } else if (bestScore >= cfg.minConfidence) {
            candidate = Activity.UNKNOWN;
            candidateConf = 1 - (bestScore - secondScore);
            ambiguous = true;
            reason = String.format("ambiguous: %s %.2f vs %s %.2f", best, bestScore, second, secondScore);
        } else if (bestScore < cfg.idleThreshold && motionAvg < cfg.idleMotionThreshold) {
            candidate = Activity.IDLE;
            candidateConf = 1 - bestScore;
            reason = String.format("no activity evidence (max %.2f), low motion %.3f", bestScore, motionAvg);
        } else {
            candidate = Activity.UNKNOWN;
            candidateConf = 1 - bestScore;
            reason = String.format("insufficient evidence (max %s %.2f)", best, bestScore);
        }

        int minFrames = Math.min(cfg.windowSize, cfg.switchFrames);
        if (window.size() < minFrames) {
            state = new ActivityState(Activity.UNKNOWN, 0, smoothed, false, 0, "warming up");
            return state;
        }

        if (candidate == state.activity()) {
            pending = null;
            pendingCount = 0;
            state = new ActivityState(candidate, candidateConf, smoothed, ambiguous, state.framesInState() + 1, reason);
        } else {
            if (candidate == pending) pendingCount++; else { pending = candidate; pendingCount = 1; }
            // Leaving the warm-up UNKNOWN state is immediate once the window is filled enough.
            boolean firstDecision = state.framesInState() == 0 && state.activity() == Activity.UNKNOWN;
            if (pendingCount >= cfg.switchFrames || firstDecision) {
                state = new ActivityState(candidate, candidateConf, smoothed, ambiguous, 1, reason);
                pending = null;
                pendingCount = 0;
            } else {
                // Keep the current state but refresh its smoothed confidence.
                double conf = state.activity().isRecognisedActivity() ? smoothed.get(state.activity()) : state.confidence();
                state = new ActivityState(state.activity(), conf, smoothed, ambiguous, state.framesInState() + 1,
                        "holding (" + candidate + " pending " + pendingCount + "/" + cfg.switchFrames + ")");
            }
        }
        return state;
    }

    public ActivityState current() { return state; }

    public void reset() {
        window.clear();
        state = ActivityState.initial();
        pending = null;
        pendingCount = 0;
    }
}
