package com.sbvision.world;

import com.sbvision.config.AppConfig;
import com.sbvision.vision.text.PixelTextReader;
import org.opencv.core.Mat;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the location from a full-resolution frame: the area line of the scoreboard sidebar
 * (matched against the {@link WorldCatalog}) and the coordinates on the F3 screen, both with the
 * {@link PixelTextReader}. Never moves the player or sends input; it only looks at the screen.
 */
public final class LocationReader {
    // Modern F3: "XYZ: 12.345 / 64.00000 / -45.678"
    private static final Pattern XYZ = Pattern.compile("XYZ:\\s*(-?\\d+(?:\\.\\d+)?)\\s*/\\s*(-?\\d+(?:\\.\\d+)?)\\s*/\\s*(-?\\d+(?:\\.\\d+)?)");
    // Same line when "XYZ" or "-" are not learned yet: three decimals separated by slashes is distinctive
    // (a date like 03/31/23 has no decimals). An unknown glyph right before a number can only be '-'.
    private static final Pattern SLASHED = Pattern.compile("([?-]?)(\\d+\\.\\d+)\\s*/\\s*([?-]?)(\\d+\\.\\d+)\\s*/\\s*([?-]?)(\\d+\\.\\d+)");
    // 1.8.9 F3: "x: 12.345 (12) // c: 0 (12)", one line per axis.
    private static final Pattern AXIS = Pattern.compile("^([xyzXYZ]):\\s*(-?\\d+(?:\\.\\d+)?)");
    // "Block: 12 64 -46"
    private static final Pattern BLOCK = Pattern.compile("Block:\\s*(-?\\d+)\\s+(-?\\d+)\\s+(-?\\d+)");

    private final PixelTextReader reader;
    private final WorldCatalog catalog;
    private final AppConfig.Location cfg;

    public LocationReader(PixelTextReader reader, WorldCatalog catalog, AppConfig.Location cfg) {
        this.reader = reader;
        this.catalog = catalog;
        this.cfg = cfg;
    }

    public WorldCatalog catalog() { return catalog; }
    public PixelTextReader textReader() { return reader; }

    public LocationReading read(Mat fullResBgr) {
        int w = fullResBgr.cols(), h = fullResBgr.rows();
        List<PixelTextReader.Line> side = reader.read(fullResBgr, PixelTextReader.fractionRect(cfg.scoreboardRegion, w, h));
        List<PixelTextReader.Line> dbg = reader.read(fullResBgr, PixelTextReader.fractionRect(cfg.debugRegion, w, h));
        WorldCatalog.Match best = null;
        String bestLine = null;
        for (var l : side) {
            // Scenery right next to the sidebar can add junk "words" to a line, so every run of
            // consecutive words is tried as an area name.
            String[] words = stripScore(l.text()).trim().split("\\s+");
            for (int i = 0; i < words.length; i++) {
                StringBuilder sb = new StringBuilder();
                for (int j = i; j < Math.min(words.length, i + 5); j++) {
                    if (j > i) sb.append(' ');
                    sb.append(words[j]);
                    Optional<WorldCatalog.Match> m = catalog.matchArea(sb.toString(), cfg.minAreaSimilarity);
                    if (m.isPresent() && (best == null || m.get().similarity() > best.similarity())) {
                        best = m.get();
                        bestLine = l.text();
                    }
                }
            }
        }
        return new LocationReading(side, dbg, best, bestLine, parseCoordinates(dbg.stream().map(PixelTextReader.Line::text).toList()));
    }

    /** Removes the red score number Minecraft draws at the right end of each sidebar line. */
    static String stripScore(String s) {
        return s.replaceFirst("\\s+\\d+$", "");
    }

    private static double signed(String sign, String num) {
        double v = Double.parseDouble(num);
        return sign.isEmpty() ? v : -v;
    }

    /** x, y, z from F3 text lines, or null. */
    public static double[] parseCoordinates(List<String> lines) {
        Double x = null, y = null, z = null;
        for (String raw : lines) {
            String s = raw.trim();
            Matcher m = XYZ.matcher(s);
            if (m.find()) return new double[]{Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3))};
            m = SLASHED.matcher(s);
            if (m.find()) {
                return new double[]{signed(m.group(1), m.group(2)), signed(m.group(3), m.group(4)), signed(m.group(5), m.group(6))};
            }
            m = BLOCK.matcher(s);
            if (m.find() && x == null) {
                x = Double.parseDouble(m.group(1)); y = Double.parseDouble(m.group(2)); z = Double.parseDouble(m.group(3));
                continue;
            }
            m = AXIS.matcher(s);
            if (m.find()) {
                double v = Double.parseDouble(m.group(2));
                switch (Character.toLowerCase(m.group(1).charAt(0))) {
                    case 'x' -> x = v;
                    case 'y' -> y = v;
                    default -> z = v;
                }
            }
        }
        return x != null && z != null ? new double[]{x, y == null ? Double.NaN : y, z} : null;
    }
}
