package com.sbvision.vision.text;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Maps the exact pixel pattern of a Minecraft font glyph (after removing the GUI scale) to its
 * character. The Minecraft font is a fixed bitmap font, so a glyph seen once is recognised
 * exactly from then on. Every entry comes from a real labelled screenshot (see
 * {@code --learn-glyphs}); the bank never guesses a glyph it has not been shown.
 */
public final class GlyphBank {
    /** Stored form of one glyph. */
    public static final class Entry {
        public String key;
        public String ch;
        public String source;
        public Entry() {}
        public Entry(String key, String ch, String source) { this.key = key; this.ch = ch; this.source = source; }
    }

    public static final class FileFormat {
        public String description = "Minecraft font glyphs learned from labelled screenshots. key = width:rows (hex).";
        public List<Entry> glyphs = new ArrayList<>();
    }

    private final Map<String, Entry> byKey = new ConcurrentHashMap<>();

    public static GlyphBank empty() { return new GlyphBank(); }

    public static GlyphBank load(Path p) throws IOException {
        GlyphBank b = new GlyphBank();
        if (Files.exists(p)) {
            FileFormat f = new ObjectMapper().readValue(p.toFile(), FileFormat.class);
            for (Entry e : f.glyphs) if (e.key != null && e.ch != null) b.byKey.put(e.key, e);
        }
        return b;
    }

    public void save(Path p) throws IOException {
        if (p.getParent() != null) Files.createDirectories(p.getParent());
        FileFormat f = new FileFormat();
        Map<String, Entry> sorted = new LinkedHashMap<>();
        byKey.values().stream().sorted((a, b) -> a.ch.equals(b.ch) ? a.key.compareTo(b.key) : a.ch.compareTo(b.ch))
                .forEach(e -> sorted.put(e.key, e));
        f.glyphs.addAll(sorted.values());
        new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValue(p.toFile(), f);
    }

    public int size() { return byKey.size(); }

    /** Number of distinct characters known. */
    public long characterCount() { return byKey.values().stream().map(e -> e.ch).distinct().count(); }

    /**
     * Adds a glyph. Returns false (and keeps the old one) if the same pattern is already mapped to a
     * different character, which means a labelling mistake somewhere.
     */
    public boolean learn(String key, String ch, String source) {
        Entry old = byKey.get(key);
        if (old != null) return old.ch.equals(ch);
        byKey.put(key, new Entry(key, ch, source));
        return true;
    }

    /** Exact match, else the nearest glyph of the same width within a small pixel distance, else null. */
    public String lookup(String key) {
        Entry e = byKey.get(key);
        if (e != null) return e.ch;
        int w = width(key);
        long[] bits = bits(key);
        int maxDist = 1; // the font is exact; allow one flipped pixel from compression or edge sampling
        String best = null;
        int bestD = Integer.MAX_VALUE;
        boolean tie = false;
        for (Entry c : byKey.values()) {
            if (width(c.key) != w) continue;
            long[] cb = bits(c.key);
            if (cb.length != bits.length) continue;
            int d = 0;
            for (int i = 0; i < cb.length; i++) d += Long.bitCount(cb[i] ^ bits[i]);
            if (d < bestD) { bestD = d; best = c.ch; tie = false; }
            else if (d == bestD && !c.ch.equals(best)) tie = true;
        }
        return bestD <= maxDist && !tie ? best : null;
    }

    static int width(String key) { return Integer.parseInt(key.substring(0, key.indexOf(':'))); }

    static long[] bits(String key) {
        String[] rows = key.substring(key.indexOf(':') + 1).split("\\.");
        long[] out = new long[rows.length];
        for (int i = 0; i < rows.length; i++) out[i] = Long.parseLong(rows[i], 16);
        return out;
    }

    /** Builds a key from a glyph bitmap ({@code rows[y][x]}). */
    public static String key(boolean[][] rows, int width) {
        StringBuilder sb = new StringBuilder().append(width).append(':');
        for (int y = 0; y < rows.length; y++) {
            long v = 0;
            for (int x = 0; x < width; x++) if (rows[y][x]) v |= 1L << x;
            if (y > 0) sb.append('.');
            sb.append(Long.toHexString(v));
        }
        return sb.toString();
    }
}
