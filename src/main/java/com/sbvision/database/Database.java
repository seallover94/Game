package com.sbvision.database;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * SQLite access with versioned schema migrations (PRAGMA user_version). A single connection is
 * shared and every operation is serialised through {@link #withConnection}, which is the simplest
 * correct concurrency model for SQLite; heavy writers go through {@link AsyncRecognitionRecorder}.
 */
public final class Database implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(Database.class);

    @FunctionalInterface
    public interface SqlWork<T> { T run(Connection c) throws SQLException; }

    private static final List<String> V1 = List.of(
            """
            CREATE TABLE recognitions (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              ts INTEGER NOT NULL, source TEXT, activity TEXT NOT NULL, confidence REAL NOT NULL,
              mining_score REAL, fishing_score REAL, farming_score REAL,
              processing_ms REAL, model_active INTEGER, object_count INTEGER, ambiguous INTEGER)""",
            "CREATE INDEX idx_recognitions_ts ON recognitions(ts)",
            """
            CREATE TABLE events (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              ts INTEGER NOT NULL, type TEXT NOT NULL, activity TEXT, confidence REAL, detail TEXT)""",
            "CREATE INDEX idx_events_type ON events(type)",
            """
            CREATE TABLE activity_sessions (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              activity TEXT NOT NULL, start_ts INTEGER NOT NULL, end_ts INTEGER NOT NULL,
              avg_confidence REAL, frames INTEGER)""",
            """
            CREATE TABLE dataset_images (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              path TEXT NOT NULL UNIQUE, sha256 TEXT NOT NULL, width INTEGER, height INTEGER,
              activity_label TEXT, split TEXT NOT NULL DEFAULT 'train', source TEXT,
              captured_at INTEGER NOT NULL, notes TEXT)""",
            "CREATE INDEX idx_dataset_split ON dataset_images(split)",
            """
            CREATE TABLE annotations (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              image_id INTEGER NOT NULL REFERENCES dataset_images(id) ON DELETE CASCADE,
              label TEXT NOT NULL, x REAL NOT NULL, y REAL NOT NULL, w REAL NOT NULL, h REAL NOT NULL,
              created_at INTEGER NOT NULL)""",
            "CREATE INDEX idx_annotations_image ON annotations(image_id)",
            """
            CREATE TABLE model_versions (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              file_name TEXT NOT NULL, version TEXT, sha256 TEXT NOT NULL, labels_json TEXT,
              size_bytes INTEGER, registered_at INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 0, notes TEXT,
              UNIQUE(file_name, sha256))""",
            """
            CREATE TABLE evaluations (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              model_version_id INTEGER REFERENCES model_versions(id),
              kind TEXT NOT NULL, split TEXT, precision REAL, recall REAL, f1 REAL, map50 REAL, accuracy REAL,
              tp INTEGER, fp INTEGER, fn INTEGER, details_json TEXT, created_at INTEGER NOT NULL)""",
            """
            CREATE TABLE error_cases (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              evaluation_id INTEGER NOT NULL REFERENCES evaluations(id) ON DELETE CASCADE,
              image_id INTEGER, kind TEXT NOT NULL, label TEXT, predicted TEXT, confidence REAL, box_json TEXT)""",
            "CREATE INDEX idx_error_cases_eval ON error_cases(evaluation_id)");

    /** v2: location (scoreboard area, F3 coordinates) on events and recognitions; combat score. */
    private static final List<String> V2 = List.of(
            "ALTER TABLE events ADD COLUMN area TEXT",
            "ALTER TABLE events ADD COLUMN island TEXT",
            "ALTER TABLE events ADD COLUMN x REAL",
            "ALTER TABLE events ADD COLUMN y REAL",
            "ALTER TABLE events ADD COLUMN z REAL",
            "ALTER TABLE recognitions ADD COLUMN combat_score REAL",
            "ALTER TABLE recognitions ADD COLUMN area TEXT",
            "ALTER TABLE recognitions ADD COLUMN island TEXT",
            "ALTER TABLE recognitions ADD COLUMN x REAL",
            "ALTER TABLE recognitions ADD COLUMN z REAL",
            "CREATE INDEX idx_events_area ON events(area)",
            "CREATE INDEX idx_recognitions_area ON recognitions(area)");

    private static final List<List<String>> MIGRATIONS = List.of(V1, V2);

    private final Connection conn;
    private final String url;

    private Database(String url) {
        this.url = url;
        try {
            conn = DriverManager.getConnection(url);
            try (Statement s = conn.createStatement()) {
                s.execute("PRAGMA foreign_keys = ON");
                if (!url.contains(":memory:")) {
                    s.execute("PRAGMA journal_mode = WAL");
                    s.execute("PRAGMA synchronous = NORMAL");
                }
                s.execute("PRAGMA busy_timeout = 5000");
            }
            migrate();
        } catch (SQLException e) {
            throw new DatabaseException("Cannot open database " + url + ": " + e.getMessage(), e);
        }
    }

    public static Database open(Path file) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
        } catch (java.io.IOException e) {
            throw new DatabaseException("Cannot create database directory for " + file, e);
        }
        return new Database("jdbc:sqlite:" + file);
    }

    public static Database inMemory() { return new Database("jdbc:sqlite::memory:"); }

    private void migrate() throws SQLException {
        int version;
        try (Statement s = conn.createStatement(); var rs = s.executeQuery("PRAGMA user_version")) {
            version = rs.next() ? rs.getInt(1) : 0;
        }
        for (int v = version; v < MIGRATIONS.size(); v++) {
            boolean auto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try (Statement s = conn.createStatement()) {
                for (String sql : MIGRATIONS.get(v)) s.execute(sql);
                s.execute("PRAGMA user_version = " + (v + 1));
                conn.commit();
                LOG.info("Database migrated to schema v{}", v + 1);
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(auto);
            }
        }
    }

    public int schemaVersion() {
        return withConnection(c -> {
            try (Statement s = c.createStatement(); var rs = s.executeQuery("PRAGMA user_version")) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });
    }

    public synchronized <T> T withConnection(SqlWork<T> work) {
        try {
            return work.run(conn);
        } catch (SQLException e) {
            throw new DatabaseException("Database error: " + e.getMessage(), e);
        }
    }

    /** Runs work in a transaction; rolls back on any failure. */
    public synchronized <T> T inTransaction(SqlWork<T> work) {
        try {
            boolean auto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                T r = work.run(conn);
                conn.commit();
                return r;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(auto);
            }
        } catch (SQLException e) {
            throw new DatabaseException("Transaction failed: " + e.getMessage(), e);
        }
    }

    public String url() { return url; }

    @Override
    public synchronized void close() {
        try {
            conn.close();
        } catch (SQLException e) {
            LOG.warn("Error closing database: {}", e.getMessage());
        }
    }
}
