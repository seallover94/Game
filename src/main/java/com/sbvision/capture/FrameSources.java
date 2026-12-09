package com.sbvision.capture;

import java.awt.Rectangle;
import java.nio.file.Files;
import java.nio.file.Path;

/** Factory that builds a {@link FrameSource} from a textual spec (see config "capture.source"). */
public final class FrameSources {
    private FrameSources() {}

    public static FrameSource fromSpec(String spec) {
        if (spec == null || spec.isBlank()) throw new IllegalArgumentException("Empty source spec");
        String s = spec.trim();
        if (s.equals("screen")) return new ScreenCaptureSource(null);
        if (s.startsWith("screen:")) {
            String[] p = s.substring(7).split(",");
            if (p.length != 4) throw new IllegalArgumentException("screen region must be x,y,w,h: " + s);
            try {
                return new ScreenCaptureSource(new Rectangle(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()),
                        Integer.parseInt(p[2].trim()), Integer.parseInt(p[3].trim())));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid screen region: " + s, e);
            }
        }
        if (s.startsWith("folder:") || s.startsWith("image:")) {
            return new ImageFolderSource(Path.of(s.substring(s.indexOf(':') + 1)));
        }
        if (s.startsWith("video:")) return new VideoFileSource(Path.of(s.substring(6)));
        // Bare path: guess.
        Path p = Path.of(s);
        if (Files.isDirectory(p) || ImageFolderSource.isImage(p)) return new ImageFolderSource(p);
        if (Files.isRegularFile(p)) return new VideoFileSource(p);
        throw new IllegalArgumentException("Unrecognised source spec: " + s);
    }
}
