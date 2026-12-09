package com.sbvision.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sbvision.vision.text.GlyphBank;
import com.sbvision.vision.text.PixelTextReader;
import org.opencv.core.Mat;
import org.opencv.core.Rect;
import org.opencv.imgcodecs.Imgcodecs;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Command-line helpers for the HUD text reader:
 * <ul>
 *   <li>{@code --read-text <image> [--region x,y,w,h]}: print every text line found, glyph by glyph.</li>
 *   <li>{@code --learn-glyphs <labels.json>}: teach the glyph bank from screenshots whose text is known.</li>
 * </ul>
 * Labels file: {@code [{"image": "shot.png", "region": [x,y,w,h], "lines": ["Purse: 550,108", "? Village"]}]}.
 * Region is optional (whole image). Each read line is matched to the first unused expected line with
 * the same number of glyphs; {@code ?} in an expected line skips that glyph (icons).
 */
public final class TextTools {
    private TextTools() {}

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public static final class LabelEntry {
        public String image;
        public String source;
        public List<Integer> region;
        public List<String> lines = new ArrayList<>();
    }

    public static void readText(GlyphBank bank, Path image, Rect region, PrintStream out) {
        Mat img = Imgcodecs.imread(image.toString());
        if (img.empty()) throw new IllegalArgumentException("Cannot read image " + image);
        Rect r = region != null ? region : new Rect(0, 0, img.cols(), img.rows());
        var lines = new PixelTextReader(bank).read(img, r);
        out.printf("%d line(s) in %s (glyph bank: %d glyphs, %d characters)%n", lines.size(), image, bank.size(), bank.characterCount());
        for (var l : lines) {
            out.printf("  [%4d,%4d %3dx%2d scale=%d glyphs=%2d unknown=%2d rgb=%3.0f,%3.0f,%3.0f] %s%n",
                    l.box().x, l.box().y, l.box().width, l.box().height, l.scale(), l.glyphs().size(), l.unknownCount(),
                    l.colorBgr()[2], l.colorBgr()[1], l.colorBgr()[0], l.text());
        }
        img.release();
    }

    /** Returns the number of new glyphs learned. */
    public static int learn(GlyphBank bank, Path labelsFile, PrintStream out) throws IOException {
        LabelEntry[] entries = new ObjectMapper().readValue(labelsFile.toFile(), LabelEntry[].class);
        Path base = labelsFile.toAbsolutePath().getParent();
        int total = 0;
        for (LabelEntry e : entries) {
            Path imgPath = base.resolve(e.image);
            Mat img = Imgcodecs.imread(imgPath.toString());
            if (img.empty()) { out.println("  skipped (unreadable): " + imgPath); continue; }
            Rect r = e.region != null && e.region.size() == 4
                    ? new Rect(e.region.get(0), e.region.get(1), e.region.get(2), e.region.get(3))
                    : new Rect(0, 0, img.cols(), img.rows());
            var lines = new PixelTextReader(bank).read(img, r);
            boolean[] used = new boolean[e.lines.size()];
            for (var l : lines) {
                for (int i = 0; i < e.lines.size(); i++) {
                    if (used[i]) continue;
                    int added = PixelTextReader.learn(bank, l, e.lines.get(i), e.image);
                    if (added >= 0) {
                        used[i] = true;
                        total += added;
                        out.printf("  %-40s <- \"%s\" (+%d)%n", l.text(), e.lines.get(i), added);
                        break;
                    }
                }
            }
            for (int i = 0; i < used.length; i++) {
                if (!used[i]) out.printf("  not matched in %s: \"%s\"%n", e.image, e.lines.get(i));
            }
            img.release();
        }
        return total;
    }
}
