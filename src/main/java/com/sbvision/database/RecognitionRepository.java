package com.sbvision.database;

import com.sbvision.world.PlayerLocation;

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
                      processing_ms, model_active, object_count, ambiguous, combat_score, area, island, x, z)
                      VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""")) {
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
                    ps.setDouble(12, r.frameScore(Activity.COMBAT));
                    PlayerLocation loc = r.location() == null ? PlayerLocation.UNKNOWN : r.location();
                    ps.setString(13, loc.area());
                    ps.setString(14, loc.island());
                    setNullable(ps, 15, loc.x());
                    setNullable(ps, 16, loc.z());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    /** An event and where the player was when it happened. */
    public record LocatedEvent(VisionEvent event, PlayerLocation location) {}

    /** Per-area totals for the world map. */
    public record AreaSummary(String area, String island, long frames, Map<String, Long> eventCounts, Instant lastSeen) {
        public long events() { return eventCounts.values().stream().mapToLong(Long::longValue).sum(); }
    }

    /** One located event with coordinates. */
    public record EventPoint(Instant ts, String type, String area, double x, double z) {}

    public void insertEvents(List<VisionEvent> events) {
        insertLocatedEvents(events.stream().map(e -> new LocatedEvent(e, PlayerLocation.UNKNOWN)).toList());
    }

    public void insertLocatedEvents(List<LocatedEvent> events) {
        if (events.isEmpty()) return;
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO events(ts, type, activity, confidence, detail, area, island, x, y, z) VALUES (?,?,?,?,?,?,?,?,?,?)")) {
                for (LocatedEvent le : events) {
                    VisionEvent e = le.event();
                    PlayerLocation loc = le.location() == null ? PlayerLocation.UNKNOWN : le.location();
                    ps.setString(6, loc.area());
                    ps.setString(7, loc.island());
                    setNullable(ps, 8, loc.x());
                    setNullable(ps, 9, loc.y());
                    setNullable(ps, 10, loc.z());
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

    private static void setNullable(PreparedStatement ps, int i, Double v) throws java.sql.SQLException {
        if (v == null) ps.setNull(i, java.sql.Types.REAL);
        else ps.setDouble(i, v);
    }

    /** Every area seen, with frames recorded there and events by type, most visited first. */
    public List<AreaSummary> areaSummaries() {
        return db.withConnection(c -> {
            Map<String, AreaSummary> out = new java.util.LinkedHashMap<>();
            try (var st = c.createStatement(); var rs = st.executeQuery(
                    "SELECT area, MAX(island), COUNT(*), MAX(ts) FROM recognitions WHERE area IS NOT NULL GROUP BY area ORDER BY 3 DESC")) {
                while (rs.next()) out.put(rs.getString(1), new AreaSummary(rs.getString(1), rs.getString(2), rs.getLong(3),
                        new java.util.LinkedHashMap<>(), Instant.ofEpochMilli(rs.getLong(4))));
            }
            try (var st = c.createStatement(); var rs = st.executeQuery(
                    "SELECT area, MAX(island), type, COUNT(*), MAX(ts) FROM events WHERE area IS NOT NULL GROUP BY area, type ORDER BY 4 DESC")) {
                while (rs.next()) {
                    String a = rs.getString(1);
                    AreaSummary s = out.computeIfAbsent(a, k -> {
                        try {
                            return new AreaSummary(k, rs.getString(2), 0, new java.util.LinkedHashMap<>(), Instant.ofEpochMilli(rs.getLong(5)));
                        } catch (java.sql.SQLException ex) { throw new IllegalStateException(ex); }
                    });
                    s.eventCounts().put(rs.getString(3), rs.getLong(4));
                }
            }
            return new java.util.ArrayList<>(out.values());
        });
    }

    /** Events that have coordinates (F3 was readable), newest first; area null = all areas. */
    public List<EventPoint> eventPoints(String area, int limit) {
        return db.withConnection(c -> {
            String sql = "SELECT ts, type, area, x, z FROM events WHERE x IS NOT NULL AND z IS NOT NULL"
                    + (area == null ? "" : " AND area = ?") + " ORDER BY ts DESC LIMIT ?";
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                int i = 1;
                if (area != null) ps.setString(i++, area);
                ps.setInt(i, limit);
                List<EventPoint> out = new java.util.ArrayList<>();
                try (var rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new EventPoint(Instant.ofEpochMilli(rs.getLong(1)), rs.getString(2), rs.getString(3),
                            rs.getDouble(4), rs.getDouble(5)));
                }
                return out;
            }
        });
    }
}
