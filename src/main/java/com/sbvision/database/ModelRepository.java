package com.sbvision.database;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sbvision.models.ModelDescriptor;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Model version registry plus evaluation results and their false-positive / false-negative cases. */
public final class ModelRepository {
    public record ModelVersionRow(long id, String fileName, String version, String sha256, String labelsJson,
                                  long sizeBytes, Instant registeredAt, boolean active) {}
    public record EvaluationRow(long id, Long modelVersionId, String kind, String split, double precision, double recall,
                                double f1, double map50, double accuracy, int tp, int fp, int fn, String detailsJson,
                                Instant createdAt) {}
    public record ErrorCaseRow(long evaluationId, Long imageId, String kind, String label, String predicted,
                               double confidence, String boxJson) {}

    private static Long nullableLong(ResultSet rs, int col) throws java.sql.SQLException {
        long v = rs.getLong(col);
        return rs.wasNull() ? null : v;
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private final Database db;

    public ModelRepository(Database db) { this.db = db; }

    /** Registers a model file version (idempotent on file name + checksum). Returns its id. */
    public long register(ModelDescriptor d) {
        String labels;
        try {
            labels = JSON.writeValueAsString(d.metadata() == null ? List.of() : d.metadata().labels);
        } catch (JsonProcessingException e) {
            labels = "[]";
        }
        String l = labels;
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO model_versions(file_name, version, sha256, labels_json, size_bytes, registered_at)
                    VALUES (?,?,?,?,?,?) ON CONFLICT(file_name, sha256) DO NOTHING""")) {
                ps.setString(1, d.fileName()); ps.setString(2, d.version()); ps.setString(3, d.sha256());
                ps.setString(4, l); ps.setLong(5, d.sizeBytes()); ps.setLong(6, System.currentTimeMillis());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT id FROM model_versions WHERE file_name = ? AND sha256 = ?")) {
                ps.setString(1, d.fileName()); ps.setString(2, d.sha256());
                try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getLong(1); }
            }
        });
    }

    public void setActive(long id) {
        db.inTransaction(c -> {
            try (Statement s = c.createStatement()) { s.executeUpdate("UPDATE model_versions SET active = 0"); }
            try (PreparedStatement ps = c.prepareStatement("UPDATE model_versions SET active = 1 WHERE id = ?")) {
                ps.setLong(1, id);
                return ps.executeUpdate();
            }
        });
    }

    public List<ModelVersionRow> versions() {
        return db.withConnection(c -> {
            List<ModelVersionRow> out = new ArrayList<>();
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery(
                    "SELECT id, file_name, version, sha256, labels_json, size_bytes, registered_at, active FROM model_versions ORDER BY id DESC")) {
                while (rs.next()) out.add(new ModelVersionRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getLong(6), Instant.ofEpochMilli(rs.getLong(7)), rs.getInt(8) == 1));
            }
            return out;
        });
    }

    public Optional<ModelVersionRow> active() { return versions().stream().filter(ModelVersionRow::active).findFirst(); }

    public long saveEvaluation(EvaluationRow e, List<ErrorCaseRow> cases) {
        return db.inTransaction(c -> {
            long id;
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO evaluations(model_version_id, kind, split, precision, recall, f1, map50, accuracy, tp, fp, fn,
                      details_json, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)""", Statement.RETURN_GENERATED_KEYS)) {
                ps.setObject(1, e.modelVersionId()); ps.setString(2, e.kind()); ps.setString(3, e.split());
                ps.setDouble(4, e.precision()); ps.setDouble(5, e.recall()); ps.setDouble(6, e.f1());
                ps.setDouble(7, e.map50()); ps.setDouble(8, e.accuracy());
                ps.setInt(9, e.tp()); ps.setInt(10, e.fp()); ps.setInt(11, e.fn());
                ps.setString(12, e.detailsJson()); ps.setLong(13, System.currentTimeMillis());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); id = rs.getLong(1); }
            }
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO error_cases(evaluation_id, image_id, kind, label, predicted, confidence, box_json)
                    VALUES (?,?,?,?,?,?,?)""")) {
                for (ErrorCaseRow ec : cases) {
                    ps.setLong(1, id); ps.setObject(2, ec.imageId()); ps.setString(3, ec.kind()); ps.setString(4, ec.label());
                    ps.setString(5, ec.predicted()); ps.setDouble(6, ec.confidence()); ps.setString(7, ec.boxJson());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return id;
        });
    }

    public List<EvaluationRow> evaluations(int limit) {
        return db.withConnection(c -> {
            List<EvaluationRow> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT id, model_version_id, kind, split, precision, recall, f1, map50, accuracy, tp, fp, fn, details_json, created_at
                    FROM evaluations ORDER BY id DESC LIMIT ?""")) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new EvaluationRow(rs.getLong(1), nullableLong(rs, 2), rs.getString(3),
                            rs.getString(4), rs.getDouble(5), rs.getDouble(6), rs.getDouble(7), rs.getDouble(8), rs.getDouble(9),
                            rs.getInt(10), rs.getInt(11), rs.getInt(12), rs.getString(13), Instant.ofEpochMilli(rs.getLong(14))));
                }
            }
            return out;
        });
    }

    /** Error cases of one evaluation, optionally filtered by kind (FP, FN, MISCLASSIFIED). */
    public List<ErrorCaseRow> errorCases(long evaluationId, String kind) {
        return db.withConnection(c -> {
            List<ErrorCaseRow> out = new ArrayList<>();
            String sql = "SELECT evaluation_id, image_id, kind, label, predicted, confidence, box_json FROM error_cases WHERE evaluation_id = ?"
                    + (kind == null ? "" : " AND kind = ?") + " ORDER BY id";
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setLong(1, evaluationId);
                if (kind != null) ps.setString(2, kind);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new ErrorCaseRow(rs.getLong(1), nullableLong(rs, 2), rs.getString(3),
                            rs.getString(4), rs.getString(5), rs.getDouble(6), rs.getString(7)));
                }
            }
            return out;
        });
    }
}
