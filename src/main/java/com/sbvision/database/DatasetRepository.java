package com.sbvision.database;

import com.sbvision.vision.BoundingBox;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Persistence for the labelled dataset: images, activity labels, splits and box annotations. */
public final class DatasetRepository {
    public record ImageRow(long id, String path, String sha256, int width, int height, String activityLabel,
                           String split, String source, Instant capturedAt, String notes) {}
    /** Box coordinates are normalised to [0,1] relative to image size. */
    public record AnnotationRow(long id, long imageId, String label, BoundingBox normBox) {}

    private final Database db;

    public DatasetRepository(Database db) { this.db = db; }

    public long insertImage(String path, String sha, int w, int h, String activity, String split, String source, String notes) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO dataset_images(path, sha256, width, height, activity_label, split, source, captured_at, notes)
                    VALUES (?,?,?,?,?,?,?,?,?)""", Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, path); ps.setString(2, sha); ps.setInt(3, w); ps.setInt(4, h);
                ps.setString(5, activity); ps.setString(6, split); ps.setString(7, source);
                ps.setLong(8, System.currentTimeMillis()); ps.setString(9, notes);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); return rs.getLong(1); }
            }
        });
    }

    public Optional<ImageRow> findBySha(String sha) {
        return queryImages("SELECT * FROM dataset_images WHERE sha256 = ?", sha).stream().findFirst();
    }

    public Optional<ImageRow> findById(long id) {
        return queryImages("SELECT * FROM dataset_images WHERE id = ?", id).stream().findFirst();
    }

    public List<ImageRow> images(String split) {
        return split == null ? queryImages("SELECT * FROM dataset_images ORDER BY id")
                : queryImages("SELECT * FROM dataset_images WHERE split = ? ORDER BY id", split);
    }

    private List<ImageRow> queryImages(String sql, Object... args) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
                List<ImageRow> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new ImageRow(rs.getLong("id"), rs.getString("path"), rs.getString("sha256"),
                            rs.getInt("width"), rs.getInt("height"), rs.getString("activity_label"), rs.getString("split"),
                            rs.getString("source"), Instant.ofEpochMilli(rs.getLong("captured_at")), rs.getString("notes")));
                }
                return out;
            }
        });
    }

    public void updateActivityLabel(long imageId, String activity) {
        update("UPDATE dataset_images SET activity_label = ? WHERE id = ?", activity, imageId);
    }

    public void updateSplit(long imageId, String split) {
        update("UPDATE dataset_images SET split = ? WHERE id = ?", split, imageId);
    }

    public void deleteImage(long imageId) { update("DELETE FROM dataset_images WHERE id = ?", imageId); }

    private void update(String sql, Object... args) {
        db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
                return ps.executeUpdate();
            }
        });
    }

    public long addAnnotation(long imageId, String label, BoundingBox norm) {
        if (norm.x() < 0 || norm.y() < 0 || norm.x() + norm.width() > 1.0001 || norm.y() + norm.height() > 1.0001) {
            throw new IllegalArgumentException("Annotation box must be normalised to [0,1]: " + norm);
        }
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO annotations(image_id, label, x, y, w, h, created_at) VALUES (?,?,?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, imageId); ps.setString(2, label);
                ps.setDouble(3, norm.x()); ps.setDouble(4, norm.y()); ps.setDouble(5, norm.width()); ps.setDouble(6, norm.height());
                ps.setLong(7, System.currentTimeMillis());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) { rs.next(); return rs.getLong(1); }
            }
        });
    }

    public List<AnnotationRow> annotations(long imageId) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, image_id, label, x, y, w, h FROM annotations WHERE image_id = ? ORDER BY id")) {
                ps.setLong(1, imageId);
                List<AnnotationRow> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new AnnotationRow(rs.getLong(1), rs.getLong(2), rs.getString(3),
                            new BoundingBox(rs.getDouble(4), rs.getDouble(5), rs.getDouble(6), rs.getDouble(7))));
                }
                return out;
            }
        });
    }

    public void deleteAnnotation(long id) { update("DELETE FROM annotations WHERE id = ?", id); }

    public List<String> distinctAnnotationLabels() {
        return db.withConnection(c -> {
            List<String> out = new ArrayList<>();
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT DISTINCT label FROM annotations ORDER BY label")) {
                while (rs.next()) out.add(rs.getString(1));
            }
            return out;
        });
    }

    /** Count of images per "split/activity" key. */
    public Map<String, Integer> counts() {
        return db.withConnection(c -> {
            Map<String, Integer> out = new LinkedHashMap<>();
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery("""
                    SELECT split, COALESCE(activity_label,'UNLABELED'), COUNT(*) FROM dataset_images
                    GROUP BY 1, 2 ORDER BY 1, 2""")) {
                while (rs.next()) out.put(rs.getString(1) + "/" + rs.getString(2), rs.getInt(3));
            }
            return out;
        });
    }

    public int annotationCount() {
        return db.withConnection(c -> {
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM annotations")) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });
    }
}
