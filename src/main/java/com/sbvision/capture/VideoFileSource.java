package com.sbvision.capture;

import org.opencv.core.Mat;
import org.opencv.videoio.VideoCapture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;

/** Replays a recorded gameplay video through OpenCV's VideoCapture. */
public final class VideoFileSource implements FrameSource {
    private static final Logger LOG = LoggerFactory.getLogger(VideoFileSource.class);
    private final Path path;
    private VideoCapture capture;
    private long seq;

    public VideoFileSource(Path path) { this.path = path; }

    @Override public String id() { return "video:" + path; }

    @Override
    public void open() throws CaptureException {
        if (!Files.isRegularFile(path)) throw new CaptureException("Video file not found: " + path);
        capture = new VideoCapture(path.toString());
        if (!capture.isOpened()) {
            capture.release();
            capture = null;
            throw new CaptureException("OpenCV could not open video " + path
                    + " (codec unsupported by the bundled OpenCV build? try converting to MJPEG .avi or extract frames to a folder)");
        }
        LOG.info("Video source opened: {}", path);
    }

    @Override
    public Optional<Frame> next() throws CaptureException {
        if (capture == null) throw new CaptureException("Video source not opened");
        Mat m = new Mat();
        if (!capture.read(m) || m.empty()) {
            m.release();
            return Optional.empty();
        }
        return Optional.of(new Frame(seq++, Instant.now(), m, id()));
    }

    @Override public boolean isFinite() { return true; }

    @Override
    public void close() {
        if (capture != null) {
            capture.release();
            capture = null;
        }
    }
}
