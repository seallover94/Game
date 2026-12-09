package com.sbvision.capture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.AWTException;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.util.Optional;

/**
 * Captures the desktop (or a region of it) with {@link Robot}. Read-only: it never sends input.
 * Point the region at the Minecraft window for best performance.
 */
public final class ScreenCaptureSource implements FrameSource {
    private static final Logger LOG = LoggerFactory.getLogger(ScreenCaptureSource.class);
    private final Rectangle requestedRegion;
    private Robot robot;
    private Rectangle region;
    private long seq;

    /** @param region capture region, or null for the full primary screen */
    public ScreenCaptureSource(Rectangle region) { this.requestedRegion = region; }

    @Override public String id() { return requestedRegion == null ? "screen" : "screen:" + requestedRegion; }

    @Override
    public void open() throws CaptureException {
        if (GraphicsEnvironment.isHeadless()) {
            throw new CaptureException("Screen capture is unavailable in a headless environment; use a folder: or video: source");
        }
        try {
            robot = new Robot();
            region = requestedRegion != null ? requestedRegion
                    : new Rectangle(Toolkit.getDefaultToolkit().getScreenSize());
            if (region.width <= 0 || region.height <= 0) throw new CaptureException("Invalid capture region " + region);
            LOG.info("Screen capture opened for region {}", region);
        } catch (AWTException | SecurityException e) {
            throw new CaptureException("Cannot create screen robot: " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<Frame> next() throws CaptureException {
        if (robot == null) throw new CaptureException("Screen source not opened");
        try {
            BufferedImage img = robot.createScreenCapture(region);
            return Optional.of(new Frame(seq++, Instant.now(), MatConverter.toMat(img), id()));
        } catch (RuntimeException e) {
            throw new CaptureException("Screen capture failed: " + e.getMessage(), e);
        }
    }

    @Override public boolean isFinite() { return false; }

    @Override public void close() { robot = null; }
}
