package com.sbvision.logging;

import org.slf4j.LoggerFactory;

public final class LogSetup {
    private LogSetup() {}

    public static void setRootLevel(String level) {
        try {
            Object root = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
            Class<?> levelClass = Class.forName("ch.qos.logback.classic.Level");
            var toLevel = levelClass.getMethod("toLevel", String.class, Object.class);
            Object infoLevel = levelClass.getField("INFO").get(null);
            Object resolved = toLevel.invoke(null, level, infoLevel);
            root.getClass().getMethod("setLevel", levelClass).invoke(root, resolved);
        } catch (Exception ignored) {}
    }

    public static void installUncaughtHandler() {
        org.slf4j.Logger log = LoggerFactory.getLogger("uncaught");
        Thread.setDefaultUncaughtExceptionHandler((t, e) ->
                log.error("Uncaught exception on thread {}", t.getName(), e));
    }
}
