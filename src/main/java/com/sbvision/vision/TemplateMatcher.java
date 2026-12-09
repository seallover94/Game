package com.sbvision.vision;

import org.opencv.core.Core;
import org.opencv.core.Mat;
import org.opencv.core.Size;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Multi-scale normalised template matching for fixed-appearance visual indicators (HUD icons,
 * the "!!!" bite alert, ability icons...). Templates are user-supplied crops stored as
 * templates/&lt;group&gt;/&lt;label&gt;.png where group is e.g. "fishing". Thread-safe after construction.
 */
public final class TemplateMatcher implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(TemplateMatcher.class);
    private static final double[] SCALES = {0.75, 1.0, 1.25};

    public record Template(String group, String label, Mat gray) {}
    public record Match(String group, String label, double score, BoundingBox box) {}

    private final List<Template> templates = new ArrayList<>();
    private final double threshold;

    public TemplateMatcher(double threshold) { this.threshold = threshold; }

    /** Loads all templates under dir (missing dir is fine: matching is then a no-op). */
    public static TemplateMatcher load(Path dir, double threshold) {
        TemplateMatcher tm = new TemplateMatcher(threshold);
        if (dir == null || !Files.isDirectory(dir)) {
            LOG.info("No template directory at {} - template matching disabled", dir);
            return tm;
        }
        try (Stream<Path> s = Files.walk(dir, 2)) {
            s.filter(Files::isRegularFile)
             .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png"))
             .forEach(p -> {
                 Mat g = Imgcodecs.imread(p.toString(), Imgcodecs.IMREAD_GRAYSCALE);
                 if (g.empty()) { LOG.warn("Unreadable template {}", p); return; }
                 String group = p.getParent().equals(dir) ? "general" : p.getParent().getFileName().toString();
                 String label = p.getFileName().toString().replaceFirst("\\.png$", "");
                 tm.add(new Template(group, label, g));
             });
        } catch (IOException e) {
            LOG.warn("Failed to load templates from {}: {}", dir, e.getMessage());
        }
        LOG.info("Loaded {} templates from {}", tm.templates.size(), dir);
        return tm;
    }

    public void add(Template t) { templates.add(t); }

    public int size() { return templates.size(); }

    /** Best match per template whose score exceeds the threshold. */
    public List<Match> match(Mat gray) {
        List<Match> out = new ArrayList<>();
        for (Template t : templates) {
            Match best = null;
            for (double s : SCALES) {
                int tw = (int) Math.round(t.gray().cols() * s), th = (int) Math.round(t.gray().rows() * s);
                if (tw < 4 || th < 4 || tw > gray.cols() || th > gray.rows()) continue;
                Mat scaled = new Mat(), result = new Mat();
                try {
                    Imgproc.resize(t.gray(), scaled, new Size(tw, th));
                    Imgproc.matchTemplate(gray, scaled, result, Imgproc.TM_CCOEFF_NORMED);
                    Core.MinMaxLocResult mm = Core.minMaxLoc(result);
                    if (mm.maxVal >= threshold && (best == null || mm.maxVal > best.score())) {
                        best = new Match(t.group(), t.label(), mm.maxVal, new BoundingBox(mm.maxLoc.x, mm.maxLoc.y, tw, th));
                    }
                } finally {
                    scaled.release(); result.release();
                }
            }
            if (best != null) out.add(best);
        }
        return out;
    }

    @Override
    public void close() {
        templates.forEach(t -> t.gray().release());
        templates.clear();
    }
}
