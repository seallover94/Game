package com.sbvision.brain;

import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.strategy.Objective;
import com.sbvision.strategy.Strategy;
import com.sbvision.strategy.StrategyManager;
import com.sbvision.memory.MemoryStore;
import com.sbvision.memory.Decision;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Central autonomous decision-making engine.
 * Operates the cycle: OBSERVE → UNDERSTAND → ANALYZE → PLAN → ACT → EVALUATE → LEARN
 */
public final class AiBrain implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AiBrain.class);

    public enum Phase { OBSERVE, UNDERSTAND, ANALYZE, PLAN, ACT, EVALUATE, LEARN }
    public enum State { IDLE, RUNNING, PAUSED, ERROR }

    private final StrategyManager strategyManager;
    private final MemoryStore memory;
    private final List<BrainListener> listeners = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(
            r -> { Thread t = new Thread(r, "ai-brain"); t.setDaemon(true); return t; });

    private final AtomicReference<State> state = new AtomicReference<>(State.IDLE);
    private final AtomicReference<Phase> phase = new AtomicReference<>(Phase.OBSERVE);
    private final AtomicReference<Strategy> activeStrategy = new AtomicReference<>();
    private final AtomicReference<Objective> objective = new AtomicReference<>(Objective.MAX_COINS_PER_HOUR);
    private final AtomicReference<RecognitionResult> latestObservation = new AtomicReference<>();
    private final AtomicReference<GameSituation> latestSituation = new AtomicReference<>();

    private volatile ScheduledFuture<?> tickFuture;
    private volatile Instant lastDecisionTime;
    private volatile String lastDecisionReason = "Not started";
    private final Deque<Decision> recentDecisions = new ConcurrentLinkedDeque<>();
    private static final int MAX_RECENT = 50;
    private volatile double confidence = 0.0;

    public AiBrain(StrategyManager strategyManager, MemoryStore memory) {
        this.strategyManager = Objects.requireNonNull(strategyManager);
        this.memory = Objects.requireNonNull(memory);
    }

    public void start() {
        if (state.compareAndSet(State.IDLE, State.RUNNING) || state.compareAndSet(State.PAUSED, State.RUNNING)) {
            LOG.info("AI Brain started with objective: {}", objective.get());
            tickFuture = ticker.scheduleAtFixedRate(this::tick, 0, 1, TimeUnit.SECONDS);
            notifyListeners();
        }
    }

    public void pause() {
        if (state.compareAndSet(State.RUNNING, State.PAUSED)) {
            cancelTick();
            LOG.info("AI Brain paused");
            notifyListeners();
        }
    }

    public void stop() {
        State prev = state.getAndSet(State.IDLE);
        if (prev == State.RUNNING || prev == State.PAUSED) {
            cancelTick();
            activeStrategy.set(null);
            LOG.info("AI Brain stopped");
            notifyListeners();
        }
    }

    public void setObjective(Objective obj) {
        this.objective.set(Objects.requireNonNull(obj));
        LOG.info("Objective changed to {}", obj);
    }

    public void observe(RecognitionResult result) {
        latestObservation.set(result);
    }

    public void observe(GameSituation situation) {
        latestSituation.set(situation);
    }

    private void tick() {
        try {
            if (state.get() != State.RUNNING) return;

            phase.set(Phase.OBSERVE);
            GameSituation situation = latestSituation.get();
            if (situation == null) {
                RecognitionResult obs = latestObservation.get();
                if (obs == null) return;
                situation = understand(obs);
            }

            phase.set(Phase.ANALYZE);
            List<Strategy> candidates = strategyManager.evaluate(objective.get(), situation);

            phase.set(Phase.PLAN);
            Strategy chosen = selectBest(candidates, situation);

            phase.set(Phase.ACT);
            Strategy prev = activeStrategy.getAndSet(chosen);
            boolean switched = prev == null || !prev.name().equals(chosen.name());

            phase.set(Phase.EVALUATE);
            String reason = chosen.reasoning();
            this.confidence = chosen.confidence();
            this.lastDecisionTime = Instant.now();
            this.lastDecisionReason = reason;

            Decision decision = new Decision(Instant.now(), chosen.name(), chosen.activity(),
                    reason, chosen.confidence(), chosen.estimatedCoinsPerHour(), switched);
            addDecision(decision);

            if (switched) {
                LOG.info("Strategy switched to '{}' ({}): {}", chosen.name(), chosen.activity(), reason);
                memory.recordDecision(decision);
            }

            phase.set(Phase.LEARN);
            if (prev != null && switched) {
                memory.recordStrategyOutcome(prev.name(), situation.coinsCollected(), situation.expGained());
            }

            notifyListeners();
        } catch (Exception e) {
            LOG.error("Brain tick failed", e);
            state.set(State.ERROR);
            notifyListeners();
        }
    }

    private GameSituation understand(RecognitionResult obs) {
        phase.set(Phase.UNDERSTAND);
        Activity detected = obs.state().activity();
        double conf = obs.state().confidence();
        String locationName = obs.location() != null ? obs.location().area() : "Unknown";
        return new GameSituation(detected, conf, locationName,
                0, 0, 0, false, List.of());
    }

    private Strategy selectBest(List<Strategy> candidates, GameSituation situation) {
        if (candidates.isEmpty()) {
            return Strategy.idle("No viable strategies found");
        }
        Strategy current = activeStrategy.get();
        Strategy best = candidates.getFirst();
        if (current != null && candidates.size() > 1) {
            double switchThreshold = 1.15;
            if (best.estimatedCoinsPerHour() < current.estimatedCoinsPerHour() * switchThreshold
                    && candidates.stream().anyMatch(s -> s.name().equals(current.name()))) {
                return candidates.stream().filter(s -> s.name().equals(current.name()))
                        .findFirst().orElse(best);
            }
        }
        return best;
    }

    private void addDecision(Decision d) {
        recentDecisions.addFirst(d);
        while (recentDecisions.size() > MAX_RECENT) recentDecisions.removeLast();
    }

    private void cancelTick() {
        if (tickFuture != null) { tickFuture.cancel(false); tickFuture = null; }
    }

    public void addListener(BrainListener l) { listeners.add(l); }
    public void removeListener(BrainListener l) { listeners.remove(l); }
    private void notifyListeners() { listeners.forEach(l -> { try { l.onBrainUpdate(this); } catch (Exception e) { LOG.warn("Listener error", e); } }); }

    // Accessors
    public State state() { return state.get(); }
    public Phase phase() { return phase.get(); }
    public Strategy activeStrategy() { return activeStrategy.get(); }
    public Strategy currentStrategy() { return activeStrategy.get(); }
    public Objective objective() { return objective.get(); }
    public double confidence() { return confidence; }
    public String lastDecisionReason() { return lastDecisionReason; }
    public Instant lastDecisionTime() { return lastDecisionTime; }
    public List<Decision> recentDecisions() { return new ArrayList<>(recentDecisions); }

    @Override
    public void close() {
        stop();
        ticker.shutdownNow();
    }
}
