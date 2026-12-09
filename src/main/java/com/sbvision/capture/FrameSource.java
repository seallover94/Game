package com.sbvision.capture;

import java.util.Optional;

/** A provider of frames: live screen, image folder, video file... */
public interface FrameSource extends AutoCloseable {
    /** Human readable identifier, e.g. "screen" or "folder:/x/y". */
    String id();

    void open() throws CaptureException;

    /**
     * Grabs the next frame. Returns empty when a finite source is exhausted.
     * The caller owns the returned frame.
     */
    Optional<Frame> next() throws CaptureException;

    /** True for sources with an end (files); false for live screen capture. */
    boolean isFinite();

    /** Restart a finite source from the beginning. */
    default void rewind() throws CaptureException { close(); open(); }

    @Override
    void close();
}
