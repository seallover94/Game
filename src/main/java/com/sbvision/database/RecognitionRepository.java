package com.sbvision.database;

import com.sbvision.analytics.ActivityStatistics;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.recognition.VisionEvent;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Persistence for recognition history, events and activity sessions. */
public final class RecognitionRepository {
    public record HistoryRow(Instant ts, Activity activity, double confidence, double mining, double fishing,
                             double farming, double processingMs) {}
    public record EventRow(Instant ts, String type, String activity, double confidence, String detail) {}

    private final Database db;

    public RecognitionRepository(Database db) { this.db = db; }

    public void insertBatch(List<RecognitionResult> results) {
        if (results.isEmpty()) return;
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO recognitions(ts, source, activity, confidence, mining_score, fishing_score, farming_score,
                      processing_ms, model_active, object_count, ambiguous) VALUES (?,?,?,?,?,?,?,?,?,?,?)""")) {
                for (RecognitionResult r : results) {
                    ps.setLong(1, r.timestamp().toEpochMilli());
                    ps.setString(2, r.source());
                    ps.setString(3, r.state().activity().name());
                    ps.setDouble(4, r.state().confidence());
                    ps.setDouble(5, r.frameScore(Activity.MINING));
                    ps.setDouble(6, r.frameScore(Activity.FISHING));
                    ps.setDouble(7, r.frameScore(Activity.FARMING));
                    ps.setDouble(8, r.processingMillis());
                    ps.setInt(9, r.modelActive() ? 1 : 0);
                    ps.setInt(10, r.objects().size());
                    ps.setInt(11, r.state().ambiguous() ? 1 : 0);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    public void insertEvents(List<VisionEvent> events) {
        if (events.isEmpty()) return;
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO events(ts, type, activity, confidence, detail) VALUES (?,?,?,?,?)")) {
                for (VisionEvent e : events) {
                    ps.setLong(1, e.timestamp().toEpochMilli());
                    ps.setString(2, e.type());
                    ps.setString(3, e.activity().name());
                    ps.setDouble(4, e.confidence());
                    ps.setString(5, e.detail());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    public void insertSession(ActivityStatistics.Session s) {
        db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO activity_sessions(activity, start_ts, end_ts, avg_confidence, frames) VALUES (?,?,?,?,?)")) {
                ps.setString(1, s.activity().name());
                ps.setLong(2, s.start().toEpochMilli());
                ps.setLong(3, s.end().toEpochMilli());
                ps.setDouble(4, s.avgConfidence());
                ps.setInt(5, s.frames());
                return ps.executeUpdate();
            }
        });
    }

    public List<HistoryRow> recentHistory(int limit) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT ts, activity, confidence, mining_score, fishing_score, farming_score, processing_ms
                    FROM recognitions ORDER BY ts DESC, id DESC LIMIT ?""")) {
                ps.setInt(1, limit);
                List<HistoryRow> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new HistoryRow(Instant.ofEpochMilli(rs.getLong(1)), Activity.valueOf(rs.getString(2)),
                            rs.getDouble(3), rs.getDouble(4), rs.getDouble(5), rs.getDouble(6), rs.getDouble(7)));
                }
                return out;
            }
        });
    }

    public List<EventRow> recentEvents(int limit) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT ts, type, activity, confidence, detail FROM events ORDER BY ts DESC, id DESC LIMIT ?")) {
                ps.setInt(1, limit);
                List<EventRow> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new EventRow(Instant.ofEpochMilli(rs.getLong(1)), rs.getString(2),
                            rs.getString(3), rs.getDouble(4), rs.getString(5)));
                }
                return out;
            }
        });
    }

    /** Total recorded session time per activity (all time), in milliseconds. */
    public Map<String, Long> totalMillisPerActivity() {
        return db.withConnection(c -> {
            Map<String, Long> out = new LinkedHashMap<>();
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery(
                    "SELECT activity, SUM(end_ts - start_ts) FROM activity_sessions GROUP BY activity ORDER BY 2 DESC")) {
                while (rs.next()) out.put(rs.getString(1), rs.getLong(2));
            }
            return out;
        });
    }

    public Map<String, Long> eventCounts() {
        return db.withConnection(c -> {
            Map<String, Long> out = new LinkedHashMap<>();
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery(
                    "SELECT type, COUNT(*) FROM events GROUP BY type ORDER BY 2 DESC")) {
                while (rs.next()) out.put(rs.getString(1), rs.getLong(2));
            }
            return out;
        });
    }

    public long countRecognitions() {
        return db.withConnection(c -> {
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM recognitions")) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        });
    }

    /** Deletes recognition rows older than the cutoff; returns deleted count. */
    public int pruneOlderThan(Instant cutoff) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM recognitions WHERE ts < ?")) {
                ps.setLong(1, cutoff.toEpochMilli());
                return ps.executeUpdate();
            }
        });
    }
}
