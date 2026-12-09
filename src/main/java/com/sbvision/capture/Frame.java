package com.sbvision.capture;

import org.opencv.core.Mat;

import java.time.Instant;

/**
 * One captured frame. Owns its native {@link Mat}; whoever removes a frame from the pipeline is
 * responsible for calling {@link #close()} to release native memory.
 */
public final class Frame implements AutoCloseable {
    private final long sequence;
    private final Instant timestamp;
    private final Mat image; // BGR, CV_8UC3
    private final String sourceId;
    private volatile boolean released;

    public Frame(long sequence, Instant timestamp, Mat image, String sourceId) {
        if (image == null || image.empty()) throw new IllegalArgumentException("Frame image is empty");
        this.sequence = sequence;
        this.timestamp = timestamp;
        this.image = image;
        this.sourceId = sourceId;
    }

    public long sequence() { return sequence; }
    public Instant timestamp() { return timestamp; }
    public String sourceId() { return sourceId; }
    public int width() { return image.cols(); }
    public int height() { return image.rows(); }

    public Mat image() {
        if (released) throw new IllegalStateException("Frame " + sequence + " already released");
        return image;
    }

    public boolean isReleased() { return released; }

    @Override
    public synchronized void close() {
        if (!released) {
            released = true;
            image.release();
        }
    }
}
