package com.sbvision.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Loads and saves {@link AppConfig} as JSON. Missing file =&gt; defaults are written. */
public final class ConfigLoader {
    private static final Logger LOG = LoggerFactory.getLogger(ConfigLoader.class);
    public static final Path DEFAULT_PATH = Path.of("config", "config.json");

    private final ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private final Path path;

    public ConfigLoader(Path path) { this.path = path; }

    public Path path() { return path; }

    public AppConfig load() {
        AppConfig cfg;
        if (Files.exists(path)) {
            try {
                cfg = mapper.readValue(path.toFile(), AppConfig.class);
                LOG.info("Loaded configuration from {}", path.toAbsolutePath());
            } catch (IOException e) {
                LOG.error("Invalid configuration file {} ({}); falling back to defaults", path, e.getMessage());
                cfg = new AppConfig();
            }
        } else {
            cfg = new AppConfig();
            try {
                save(cfg);
                LOG.info("No configuration found; wrote defaults to {}", path.toAbsolutePath());
            } catch (IOException e) {
                LOG.warn("Could not write default configuration: {}", e.getMessage());
            }
        }
        cfg.validate().forEach(w -> LOG.warn("Config: {}", w));
        return cfg;
    }

    /** Atomic save (write temp file then move). */
    public void save(AppConfig cfg) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        mapper.writeValue(tmp.toFile(), cfg);
        Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public AppConfig copy(AppConfig cfg) {
        return mapper.convertValue(cfg, AppConfig.class);
    }
}
