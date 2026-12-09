package com.sbvision.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import org.slf4j.LoggerFactory;

/** Runtime control over logging (log files / patterns are configured in logback.xml). */
public final class LogSetup {
    private LogSetup() {}

    public static void setRootLevel(String level) {
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        root.setLevel(Level.toLevel(level, Level.INFO));
    }

    /** Installs a default handler so uncaught exceptions on any thread are logged rather than lost. */
    public static void installUncaughtHandler() {
        org.slf4j.Logger log = LoggerFactory.getLogger("uncaught");
        Thread.setDefaultUncaughtExceptionHandler((t, e) ->
                log.error("Uncaught exception on thread {}", t.getName(), e));
    }
}
