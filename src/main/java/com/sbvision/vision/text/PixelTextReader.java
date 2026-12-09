package com.sbvision.vision.text;

import org.opencv.core.Mat;
import org.opencv.core.Rect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads Minecraft HUD text (scoreboard, F3 screen) from a full-resolution BGR frame.
 *
 * <p>Minecraft draws text with a fixed bitmap font scaled by the GUI scale, with a dark drop shadow
 * one font pixel down and right. This reader:
 * <ol>
 *   <li>marks bright pixels that have a darker shadow (or more text) diagonally below them,</li>
 *   <li>works out the GUI scale from the run lengths and removes it (one cell = one font pixel),</li>
 *   <li>splits text lines by empty rows and glyphs by empty columns,</li>
 *   <li>looks each glyph up in a {@link GlyphBank}.</li>
 * </ol>
 * Glyphs the bank has never seen come out as {@code '?'}. It needs a screen capture at the game's
 * real resolution; text scaled by a non-integer factor or heavily compressed will not read.
 */
public final class PixelTextReader {
    /** Rows kept per glyph: 7 above the baseline, the baseline row and 1 descender row. */
    public static final int GLYPH_ROWS = 9;
    /** Largest empty gap (font pixels) inside one line; the sidebar score number sits further right. */
    private static final int MAX_GLYPH_GAP = 6;
    private static final int MIN_VALUE = 150;

    public record Glyph(String key, String ch, int gridX, int width) {}

    /** One line of text. {@code box} is in frame pixels; {@code colorBgr} is the mean text colour. */
    public record Line(String text, Rect box, double[] colorBgr, int scale, List<Glyph> glyphs) {
        public int unknownCount() { return (int) glyphs.stream().filter(g -> g.ch == null).count(); }
    }

    private final GlyphBank bank;
    private volatile int lastScale;

    public PixelTextReader(GlyphBank bank) { this.bank = bank; }

    public GlyphBank bank() { return bank; }

    public List<Line> read(Mat bgr, Rect region) {
        Rect r = clip(region, bgr.cols(), bgr.rows());
        if (r.width < 8 || r.height < 8) return List.of();
        int w = r.width, h = r.height;
        byte[] px = new byte[w * h * 3];
        Mat sub = bgr.submat(r);
        if (sub.isContinuous()) sub.get(0, 0, px);
        else { Mat c = sub.clone(); c.get(0, 0, px); c.release(); }
        sub.release();

        int[] v = new int[w * h];
        for (int i = 0; i < w * h; i++) {
            int b = px[3 * i] & 0xff, g = px[3 * i + 1] & 0xff, rr = px[3 * i + 2] & 0xff;
            v[i] = Math.max(b, Math.max(g, rr));
        }
        boolean[] m = new boolean[w * h];
        for (int i = 0; i < w * h; i++) m[i] = v[i] >= MIN_VALUE;

        // GUI scale: try the last scale that worked first; otherwise every scale, keeping the one
        // where the bank recognises the most glyphs (or, with an empty bank, whose runs best fit it).
        int last = lastScale;
        if (last > 0) {
            List<Line> quick = readAtScale(px, v, m, w, h, last, r);
            if (knownGlyphs(quick) >= 3) return quick;
        }
        List<Line> best = List.of();
        double bestScore = 0;
        int bestScale = 0;
        for (int cand = 6; cand >= 1; cand--) {
            List<Line> lines = readAtScale(px, v, m, w, h, cand, r);
            double score = knownGlyphs(lines);
            if (score == 0) {
                boolean[] tc = removeLargeBlobs(shadowed(m, v, w, h, cand), w, h, 11 * cand, 14 * cand);
                if (countRuns(tc, w, h) < 20 || divisibleFraction(tc, w, h, cand) < 0.85) continue;
                // Every run length is divisible by 1, so prefer the largest scale that fits; this ranks
                // below any scale where the bank actually recognised glyphs.
                score = 0.001 * cand;
            }
            if (score > bestScore) { bestScore = score; best = lines; bestScale = cand; }
        }
        if (bestScore >= 3) lastScale = bestScale;
        return best;
    }

    private static int knownGlyphs(List<Line> lines) {
        int n = 0;
        for (Line l : lines) for (Glyph g : l.glyphs()) if (g.ch() != null && g.width() >= 2) n++; // 1-px glyphs (. : ,) match noise
        return n;
    }

    private List<Line> readAtScale(byte[] px, int[] v, boolean[] m, int w, int h, int s, Rect r) {
        boolean[] t = shadowed(m, v, w, h, s);
        // Connected pixel blobs; anything bigger than a glyph (sky, bright blocks, panels) is dropped.
        Mat bin = new Mat(h, w, org.opencv.core.CvType.CV_8UC1);
        byte[] b = new byte[w * h];
        for (int i = 0; i < b.length; i++) b[i] = (byte) (t[i] ? 255 : 0);
        bin.put(0, 0, b);
        Mat labels = new Mat(), stats = new Mat(), cents = new Mat();
        int n = org.opencv.imgproc.Imgproc.connectedComponentsWithStats(bin, labels, stats, cents, 8, org.opencv.core.CvType.CV_32S);
        int[] lab = new int[w * h];
        labels.get(0, 0, lab);
        int[] st = new int[n * 5];
        stats.get(0, 0, st);
        bin.release(); labels.release(); stats.release(); cents.release();

        // Group glyph-sized blobs into lines: vertical overlap with the line and a small horizontal gap.
        List<int[]> comps = new ArrayList<>(); // x0, x1, y0, y1, id
        for (int k = 1; k < n; k++) {
            int cx = st[5 * k], cy = st[5 * k + 1], cw = st[5 * k + 2], ch = st[5 * k + 3];
            if (ch > 10 * s || cw > 12 * s) continue;
            comps.add(new int[]{cx, cx + cw - 1, cy, cy + ch - 1, k});
        }
        comps.sort((x, y) -> Integer.compare(x[0], y[0]));
        List<int[]> boxes = new ArrayList<>();
        List<List<int[]>> members = new ArrayList<>();
        for (int[] c : comps) {
            int ch = c[3] - c[2] + 1;
            int best = -1;
            double bestOv = 0;
            for (int i = 0; i < boxes.size(); i++) {
                int[] L = boxes.get(i);
                if (c[0] - L[1] - 1 > MAX_GLYPH_GAP * s) continue;
                int ov = Math.min(c[3], L[3]) - Math.max(c[2], L[2]) + 1;
                double frac = ov / (double) Math.min(ch, L[3] - L[2] + 1);
                if (frac >= 0.5 && frac > bestOv) { bestOv = frac; best = i; }
            }
            if (best < 0) {
                boxes.add(new int[]{c[0], c[1], c[2], c[3]});
                members.add(new ArrayList<>(List.of(c)));
            } else {
                int[] L = boxes.get(best);
                L[0] = Math.min(L[0], c[0]); L[1] = Math.max(L[1], c[1]); L[2] = Math.min(L[2], c[2]); L[3] = Math.max(L[3], c[3]);
                members.get(best).add(c);
            }
        }

        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            int[] L = boxes.get(i);
            int bh = L[3] - L[2] + 1, bw = L[1] - L[0] + 1;
            if (bh < 3 * s || bh > 12 * s) continue;
            // This line's pixels only, so neighbouring scenery cannot leak in or shift the grid.
            java.util.Set<Integer> ids = new java.util.HashSet<>();
            for (int[] c : members.get(i)) ids.add(c[4]);
            boolean[] lm = new boolean[bw * bh];
            for (int yy = 0; yy < bh; yy++) {
                for (int xx = 0; xx < bw; xx++) {
                    int gi = (L[2] + yy) * w + L[0] + xx;
                    lm[yy * bw + xx] = t[gi] && ids.contains(lab[gi]);
                }
            }
            int ox = phase(lm, bw, bh, s, true), oy = phase(lm, bw, bh, s, false);
            int gw = (bw - ox + s - 1) / s, gh = (bh - oy + s - 1) / s;
            boolean[][] g = new boolean[gh][gw];
            int half = (s * s + 1) / 2;
            for (int gy = 0; gy < gh; gy++) {
                for (int gx = 0; gx < gw; gx++) {
                    int cnt = 0;
                    for (int dy = 0; dy < s; dy++) {
                        int yy = oy + gy * s + dy;
                        if (yy >= bh) break;
                        for (int dx = 0; dx < s; dx++) {
                            int xx = ox + gx * s + dx;
                            if (xx < bw && lm[yy * bw + xx]) cnt++;
                        }
                    }
                    g[gy][gx] = cnt >= half;
                }
            }
            Line line = readLine(g, 0, gh - 1, 0, gw - 1, s, L[0] + ox, L[2] + oy, r, px, t, w);
            if (line != null) lines.add(line);
        }
        lines.sort((x, y) -> x.box().y != y.box().y ? Integer.compare(x.box().y, y.box().y) : Integer.compare(x.box().x, y.box().x));
        return lines;
    }

    private Line readLine(boolean[][] g, int y0, int y1, int lx0, int lx1, int s, int ox, int oy, Rect r,
                          byte[] px, boolean[] t, int w) {
        // Column runs = glyph candidates.
        List<int[]> segs = new ArrayList<>();
        int x = lx0;
        while (x <= lx1) {
            if (!colAny(g, x, y0, y1)) { x++; continue; }
            int x0 = x;
            while (x <= lx1 && colAny(g, x, y0, y1)) x++;
            segs.add(new int[]{x0, x - 1});
        }
        if (segs.isEmpty()) return null;
        // Baseline = most common glyph bottom.
        Map<Integer, Integer> bottoms = new HashMap<>();
        for (int[] sg : segs) {
            int b = y0;
            for (int yy = y0; yy <= y1; yy++) for (int xx = sg[0]; xx <= sg[1]; xx++) if (g[yy][xx]) b = Math.max(b, yy);
            bottoms.merge(b, 1, Integer::sum);
        }
        int base = bottoms.entrySet().stream()
                .max((a, b) -> a.getValue().equals(b.getValue()) ? Integer.compare(b.getKey(), a.getKey()) : Integer.compare(a.getValue(), b.getValue()))
                .orElseThrow().getKey();
        int top = base - (GLYPH_ROWS - 3);

        StringBuilder sb = new StringBuilder();
        List<Glyph> glyphs = new ArrayList<>();
        int prevEnd = -1;
        for (int[] sg : segs) {
            int gwid = sg[1] - sg[0] + 1;
            if (gwid > 24) return null; // not text (a solid bar or block)
            if (prevEnd >= 0 && sg[0] - prevEnd - 1 >= 3) sb.append(' ');
            boolean[][] rows = new boolean[GLYPH_ROWS][gwid];
            for (int ry = 0; ry < GLYPH_ROWS; ry++) {
                int yy = top + ry;
                if (yy < 0 || yy >= g.length) continue;
                for (int xx = 0; xx < gwid; xx++) rows[ry][xx] = g[yy][sg[0] + xx];
            }
            String key = GlyphBank.key(rows, gwid);
            String ch = bank.lookup(key);
            glyphs.add(new Glyph(key, ch, sg[0], gwid));
            sb.append(ch == null ? "?" : ch);
            prevEnd = sg[1];
        }
        // Mean colour of text pixels in the line.
        int bx0 = ox + segs.get(0)[0] * s, bx1 = ox + (segs.get(segs.size() - 1)[1] + 1) * s;
        int by0 = oy + y0 * s, by1 = oy + (y1 + 1) * s;
        double cb = 0, cg = 0, cr = 0;
        int n = 0;
        for (int yy = by0; yy < by1; yy++) {
            for (int xx = bx0; xx < bx1; xx++) {
                int i = yy * w + xx;
                if (!t[i]) continue;
                cb += px[3 * i] & 0xff; cg += px[3 * i + 1] & 0xff; cr += px[3 * i + 2] & 0xff; n++;
            }
        }
        double[] col = n == 0 ? new double[3] : new double[]{cb / n, cg / n, cr / n};
        return new Line(sb.toString(), new Rect(r.x + bx0, r.y + by0, bx1 - bx0, by1 - by0), col, s, List.copyOf(glyphs));
    }

    /**
     * Text pixels: bright, and one font pixel down-right there is either more text or the drop
     * shadow, which Minecraft draws at a quarter of the text colour.
     */
    static boolean[] shadowed(boolean[] m, int[] v, int w, int h, int s) {
        boolean[] t = new boolean[w * h];
        for (int y = 0; y + s < h; y++) {
            for (int x = 0; x + s < w; x++) {
                int i = y * w + x;
                if (!m[i]) continue;
                int j = (y + s) * w + x + s;
                t[i] = m[j] || v[j] <= v[i] * 0.55;
            }
        }
        return t;
    }

    /** Drops connected regions taller or wider than a glyph can be (sky, bright blocks, UI panels). */
    static boolean[] removeLargeBlobs(boolean[] t, int w, int h, int maxH, int maxW) {
        Mat bin = new Mat(h, w, org.opencv.core.CvType.CV_8UC1);
        byte[] b = new byte[w * h];
        for (int i = 0; i < b.length; i++) b[i] = (byte) (t[i] ? 255 : 0);
        bin.put(0, 0, b);
        Mat labels = new Mat(), stats = new Mat(), cents = new Mat();
        int n = org.opencv.imgproc.Imgproc.connectedComponentsWithStats(bin, labels, stats, cents, 8, org.opencv.core.CvType.CV_32S);
        boolean[] drop = new boolean[n];
        for (int k = 1; k < n; k++) {
            int cw = (int) stats.get(k, org.opencv.imgproc.Imgproc.CC_STAT_WIDTH)[0];
            int ch = (int) stats.get(k, org.opencv.imgproc.Imgproc.CC_STAT_HEIGHT)[0];
            drop[k] = ch > maxH || cw > maxW;
        }
        int[] lab = new int[w * h];
        labels.get(0, 0, lab);
        boolean[] out = new boolean[w * h];
        for (int i = 0; i < out.length; i++) out[i] = t[i] && !drop[lab[i]];
        bin.release(); labels.release(); stats.release(); cents.release();
        return out;
    }

    static int countRuns(boolean[] m, int w, int h) {
        int n = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (m[y * w + x] && (x == 0 || !m[y * w + x - 1])) n++;
        return n;
    }

    static double divisibleFraction(boolean[] m, int w, int h, int s) {
        int ok = 0, all = 0;
        for (int y = 0; y < h; y++) {
            int run = 0;
            for (int x = 0; x <= w; x++) {
                if (x < w && m[y * w + x]) run++;
                else { if (run > 0) { all++; if (run % s == 0) ok++; } run = 0; }
            }
        }
        for (int x = 0; x < w; x++) {
            int run = 0;
            for (int y = 0; y <= h; y++) {
                if (y < h && m[y * w + x]) run++;
                else { if (run > 0) { all++; if (run % s == 0) ok++; } run = 0; }
            }
        }
        return all == 0 ? 0 : (double) ok / all;
    }

    /** GUI scale: the largest s (1..8) that divides almost every horizontal and vertical run. */
    static int estimateScale(boolean[] m, int w, int h) {
        List<Integer> runs = new ArrayList<>();
        for (int y = 0; y < h; y++) {
            int run = 0;
            for (int x = 0; x <= w; x++) {
                if (x < w && m[y * w + x]) run++;
                else { if (run > 0) runs.add(run); run = 0; }
            }
        }
        for (int x = 0; x < w; x++) {
            int run = 0;
            for (int y = 0; y <= h; y++) {
                if (y < h && m[y * w + x]) run++;
                else { if (run > 0) runs.add(run); run = 0; }
            }
        }
        if (runs.size() < 20) return 0;
        for (int s = 8; s >= 1; s--) {
            int ok = 0;
            for (int len : runs) if (len % s == 0) ok++;
            if (ok >= 0.85 * runs.size()) return s;
        }
        return 0;
    }

    /** Grid offset: the most common run start position modulo the scale. */
    private static int phase(boolean[] m, int w, int h, int s, boolean horizontal) {
        int[] count = new int[s];
        if (horizontal) {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                if (m[y * w + x] && (x == 0 || !m[y * w + x - 1])) count[x % s]++;
        } else {
            for (int x = 0; x < w; x++) for (int y = 0; y < h; y++)
                if (m[y * w + x] && (y == 0 || !m[(y - 1) * w + x])) count[y % s]++;
        }
        int best = 0;
        for (int i = 1; i < s; i++) if (count[i] > count[best]) best = i;
        return best;
    }

    private static boolean colAny(boolean[][] g, int x, int y0, int y1) {
        for (int y = y0; y <= y1; y++) if (g[y][x]) return true;
        return false;
    }

    public static Rect clip(Rect r, int w, int h) {
        int x0 = Math.max(0, r.x), y0 = Math.max(0, r.y);
        int x1 = Math.min(w, r.x + r.width), y1 = Math.min(h, r.y + r.height);
        return new Rect(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
    }

    /** Region from fractions [x, y, w, h] of the frame. */
    public static Rect fractionRect(List<Double> f, int w, int h) {
        return new Rect((int) Math.round(f.get(0) * w), (int) Math.round(f.get(1) * h),
                (int) Math.round(f.get(2) * w), (int) Math.round(f.get(3) * h));
    }

    /**
     * Teaches the bank from a line whose true text is known. Spaces in {@code expected} are ignored
     * and {@code '?'} skips a glyph (icons). Returns the number of new glyphs, or -1 if the glyph count
     * does not match (the line was segmented differently, nothing is learned).
     */
    public static int learn(GlyphBank bank, Line line, String expected, String source) {
        String chars = expected.replace(" ", "");
        int[] cps = chars.codePoints().toArray();
        if (cps.length != line.glyphs().size()) return -1;
        int added = 0;
        for (int i = 0; i < cps.length; i++) {
            String ch = new String(Character.toChars(cps[i]));
            if (ch.equals("?")) continue;
            String key = line.glyphs().get(i).key();
            boolean known = bank.lookup(key) != null;
            if (!bank.learn(key, ch, source)) {
                org.slf4j.LoggerFactory.getLogger(PixelTextReader.class).warn(
                        "Glyph {} of \"{}\" is already known as '{}', not '{}': check the label", i, expected, bank.lookup(key), ch);
                return -1;
            }
            if (!known) added++;
        }
        return added;
    }
}
