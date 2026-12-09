package com.sbvision.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ConfigLoaderTest {
    @Test
    void writesDefaultsWhenMissingAndRoundTrips(@TempDir Path dir) throws Exception {
        Path p = dir.resolve("cfg/config.json");
        ConfigLoader l = new ConfigLoader(p);
        AppConfig c = l.load();
        assertTrue(Files.exists(p));
        c.capture.targetFps = 15;
        c.colorOverrides.put("water", new AppConfig.ColorRangeConfig(1, 2, 3, 4, 5, 6));
        l.save(c);
        AppConfig back = l.load();
        assertEquals(15, back.capture.targetFps);
        assertEquals(4, back.colorOverrides.get("water").hHigh);
    }

    @Test
    void invalidJsonFallsBackToDefaults(@TempDir Path dir) throws Exception {
        Path p = dir.resolve("config.json");
        Files.writeString(p, "{ not json");
        assertEquals(10, new ConfigLoader(p).load().capture.targetFps);
    }

    @Test
    void unknownFieldsIgnoredAndBadValuesClamped(@TempDir Path dir) throws Exception {
        Path p = dir.resolve("config.json");
        Files.writeString(p, "{\"capture\":{\"targetFps\":-3,\"queueCapacity\":0,\"future\":1},\"classifier\":{\"minConfidence\":7}}");
        AppConfig c = new ConfigLoader(p).load();
        assertEquals(10, c.capture.targetFps);
        assertEquals(1, c.capture.queueCapacity);
        assertEquals(1.0, c.classifier.minConfidence);
    }
}
