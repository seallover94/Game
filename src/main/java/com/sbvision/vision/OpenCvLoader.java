package com.sbvision.vision;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Loads the native OpenCV library exactly once (bundled by the org.openpnp artifact). */
public final class OpenCvLoader {
    private static final Logger LOG = LoggerFactory.getLogger(OpenCvLoader.class);
    private static volatile boolean loaded;

    private OpenCvLoader() {}

    public static synchronized void ensureLoaded() {
        if (loaded) return;
        try {
            nu.pattern.OpenCV.loadLocally();
            loaded = true;
            LOG.info("OpenCV {} loaded", org.opencv.core.Core.VERSION);
        } catch (Throwable t) {
            throw new IllegalStateException("Unable to load native OpenCV library: " + t.getMessage(), t);
        }
    }
}
