package com.sbvision.capture;

import org.opencv.core.Mat;
import org.opencv.imgcodecs.Imgcodecs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/** Replays saved screenshots (png/jpg/bmp) from a folder, or a single image file, in name order. */
public final class ImageFolderSource implements FrameSource {
    private static final Logger LOG = LoggerFactory.getLogger(ImageFolderSource.class);
    private final Path path;
    private List<Path> files = List.of();
    private int index;
    private long seq;

    public ImageFolderSource(Path path) { this.path = path; }

    public static boolean isImage(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".bmp");
    }

    @Override public String id() { return (Files.isDirectory(path) ? "folder:" : "image:") + path; }

    @Override
    public void open() throws CaptureException {
        if (!Files.exists(path)) throw new CaptureException("Path does not exist: " + path);
        if (Files.isDirectory(path)) {
            try (Stream<Path> s = Files.list(path)) {
                files = s.filter(Files::isRegularFile).filter(ImageFolderSource::isImage).sorted().toList();
            } catch (IOException e) {
                throw new CaptureException("Cannot list " + path, e);
            }
        } else {
            files = List.of(path);
        }
        if (files.isEmpty()) throw new CaptureException("No images found in " + path);
        index = 0;
        LOG.info("Image source opened: {} images from {}", files.size(), path);
    }

    @Override
    public Optional<Frame> next() {
        while (index < files.size()) {
            Path f = files.get(index++);
            Mat m = Imgcodecs.imread(f.toString(), Imgcodecs.IMREAD_COLOR);
            if (m.empty()) {
                LOG.warn("Skipping unreadable image {}", f);
                m.release();
                continue;
            }
            return Optional.of(new Frame(seq++, Instant.now(), m, f.getFileName().toString()));
        }
        return Optional.empty();
    }

    public int size() { return files.size(); }

    @Override public boolean isFinite() { return true; }

    @Override public void rewind() { index = 0; }

    @Override public void close() { /* nothing held open */ }
}
