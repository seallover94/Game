package com.sbvision.memory;

import com.sbvision.database.Database;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Persistent memory: stores decisions, strategy outcomes, and learned performance data.
 * Bridges short-term in-memory state and long-term SQLite storage.
 */
public final class MemoryStore implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(MemoryStore.class);

    private final Database db;
    private final Deque<Decision> recentDecisions = new ConcurrentLinkedDeque<>();
    private final Deque<StrategyOutcome> recentOutcomes = new ConcurrentLinkedDeque<>();
    private static final int MAX_RECENT = 200;

    public MemoryStore(Database db) {
        this.db = Objects.requireNonNull(db);
        createTables();
    }

    private void createTables() {
        db.withConnection(c -> {
            try (var s = c.createStatement()) {
                s.execute("""
                    CREATE TABLE IF NOT EXISTS decisions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        timestamp TEXT NOT NULL,
                        strategy_name TEXT NOT NULL,
                        activity TEXT NOT NULL,
                        reason TEXT,
                        confidence REAL,
                        estimated_cph REAL,
                        was_switch INTEGER
                    )""");
                s.execute("""
                    CREATE TABLE IF NOT EXISTS strategy_outcomes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        strategy_name TEXT NOT NULL,
                        start_time TEXT NOT NULL,
                        end_time TEXT NOT NULL,
                        coins_collected INTEGER,
                        exp_gained INTEGER,
                        actual_cph REAL
                    )""");
                s.execute("""
                    CREATE TABLE IF NOT EXISTS learned_rates (
                        strategy_name TEXT PRIMARY KEY,
                        avg_cph REAL,
                        samples INTEGER,
                        last_updated TEXT
                    )""");
            }
            return null;
        });
    }

    public void recordDecision(Decision d) {
        recentDecisions.addFirst(d);
        while (recentDecisions.size() > MAX_RECENT) recentDecisions.removeLast();
        try {
            db.withConnection(c -> {
                try (PreparedStatement ps = c.prepareStatement("""
                        INSERT INTO decisions (timestamp, strategy_name, activity, reason, confidence, estimated_cph, was_switch)
                        VALUES (?, ?, ?, ?, ?, ?, ?)""")) {
                    ps.setString(1, d.timestamp().toString());
                    ps.setString(2, d.strategyName());
                    ps.setString(3, d.activity().name());
                    ps.setString(4, d.reason());
                    ps.setDouble(5, d.confidence());
                    ps.setDouble(6, d.estimatedCoinsPerHour());
                    ps.setInt(7, d.wasSwitch() ? 1 : 0);
                    ps.executeUpdate();
                }
                return null;
            });
        } catch (Exception e) {
            LOG.warn("Failed to persist decision: {}", e.getMessage());
        }
    }

    public void recordStrategyOutcome(String strategyName, long coins, long exp) {
        Instant now = Instant.now();
        StrategyOutcome outcome = new StrategyOutcome(strategyName, now.minusSeconds(60), now, coins, exp, coins * 60.0);
        recentOutcomes.addFirst(outcome);
        while (recentOutcomes.size() > MAX_RECENT) recentOutcomes.removeLast();
        try {
            db.withConnection(c -> {
                try (PreparedStatement ps = c.prepareStatement("""
                        INSERT INTO strategy_outcomes (strategy_name, start_time, end_time, coins_collected, exp_gained, actual_cph)
                        VALUES (?, ?, ?, ?, ?, ?)""")) {
                    ps.setString(1, strategyName);
                    ps.setString(2, outcome.startTime().toString());
                    ps.setString(3, outcome.endTime().toString());
                    ps.setLong(4, coins);
                    ps.setLong(5, exp);
                    ps.setDouble(6, outcome.actualCoinsPerHour());
                    ps.executeUpdate();
                }
                return null;
            });
            updateLearnedRate(strategyName, outcome.actualCoinsPerHour());
        } catch (Exception e) {
            LOG.warn("Failed to persist outcome: {}", e.getMessage());
        }
    }

    private void updateLearnedRate(String strategyName, double cph) {
        db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO learned_rates (strategy_name, avg_cph, samples, last_updated)
                    VALUES (?, ?, 1, ?)
                    ON CONFLICT(strategy_name) DO UPDATE SET
                        avg_cph = (avg_cph * samples + ?) / (samples + 1),
                        samples = samples + 1,
                        last_updated = ?""")) {
                String now = Instant.now().toString();
                ps.setString(1, strategyName);
                ps.setDouble(2, cph);
                ps.setString(3, now);
                ps.setDouble(4, cph);
                ps.setString(5, now);
                ps.executeUpdate();
            }
            return null;
        });
    }

    public Optional<Double> averageOutcome(String strategyName) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT avg_cph FROM learned_rates WHERE strategy_name = ?")) {
                ps.setString(1, strategyName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return Optional.of(rs.getDouble(1));
                    return Optional.<Double>empty();
                }
            }
        });
    }

    public List<Decision> recentDecisions(int limit) {
        return recentDecisions.stream().limit(limit).toList();
    }

    public List<StrategyOutcome> recentOutcomes(int limit) {
        return recentOutcomes.stream().limit(limit).toList();
    }

    public int totalDecisions() {
        return db.withConnection(c -> {
            try (var s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM decisions")) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });
    }

    public int totalOutcomes() {
        return db.withConnection(c -> {
            try (var s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM strategy_outcomes")) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });
    }

    @Override
    public void close() {}
}
