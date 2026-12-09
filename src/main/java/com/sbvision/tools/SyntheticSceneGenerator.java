package com.sbvision.tools;

import com.sbvision.recognition.Activity;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Point;
import org.opencv.core.Rect;
import org.opencv.core.Scalar;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Random;

/**
 * Renders SYNTHETIC, simplified Minecraft-like scenes (flat-coloured blocks with texture noise and a
 * HUD) for automated tests and for smoke-testing the pipeline without the game. They are NOT
 * real screenshots and say nothing about real-world accuracy; use real labelled screenshots
 * (see DatasetManager) to evaluate that.
 */
public final class SyntheticSceneGenerator {
    // BGR colours approximating vanilla textures.
    private static final Scalar SKY = new Scalar(255, 167, 120);
    private static final Scalar WATER = new Scalar(228, 118, 63);
    private static final Scalar STONE = new Scalar(125, 125, 125);
    private static final Scalar RUBY = new Scalar(40, 20, 200);
    private static final Scalar AMETHYST = new Scalar(200, 40, 150);
    private static final Scalar MITHRIL = new Scalar(150, 160, 70);
    private static final Scalar WHEAT = new Scalar(100, 187, 220);
    private static final Scalar STEM = new Scalar(40, 160, 60);
    private static final Scalar FARMLAND = new Scalar(40, 70, 110);
    private static final Scalar GRASS = new Scalar(60, 140, 90);
    private static final Scalar PATH = new Scalar(120, 120, 120);

    private final int width, height;
    private final Random rnd;

    public SyntheticSceneGenerator(int width, int height, long seed) {
        this.width = width;
        this.height = height;
        this.rnd = new Random(seed);
    }

    /** Scene parameters for animation: t in [0,1] drives activity-specific changes. */
    public Mat render(Activity activity, double t) {
        Mat m = new Mat(height, width, CvType.CV_8UC3, new Scalar(0, 0, 0));
        switch (activity) {
            case FISHING -> fishing(m, t);
            case MINING -> mining(m, t);
            case FARMING -> farming(m, t);
            case COMBAT -> combat(m, t);
            default -> idle(m);
        }
        addNoise(m, 6);
        hud(m);
        return m;
    }

    public Mat render(Activity activity) { return render(activity, 0); }

    private void fishing(Mat m, double t) {
        fill(m, 0, 0, width, (int) (height * 0.3), SKY);
        fill(m, 0, (int) (height * 0.3), width, height - (int) (height * 0.3), WATER);
        int bw = Math.max(8, width / 64), bh = Math.max(6, height / 60);
        int cx = width / 2, cy = (int) (height * 0.55 + t * bh * 2); // t>0 => bobber dips
        fill(m, cx - bw / 2, cy - bh, bw, bh, new Scalar(30, 30, 210));
        fill(m, cx - bw / 2, cy, bw, bh, new Scalar(240, 240, 240));
        if (t >= 0.5) { // "!!!" bite alert above the bobber
            int gw = Math.max(3, bw / 3), gh = gw * 4;
            for (int i = -1; i <= 1; i++) fill(m, cx + i * gw * 2 - gw / 2, cy - bh - gh * 2, gw, gh, new Scalar(85, 85, 255));
        }
    }

    /** Fishing variant: lava instead of water and/or a sea creature (nametag with health) next to the bobber. */
    public Mat renderFishing(boolean lava, boolean seaCreature, double t) {
        Mat m = new Mat(height, width, CvType.CV_8UC3, new Scalar(0, 0, 0));
        fishing(m, t);
        if (lava) {
            Mat mask = new Mat(), hsv = new Mat();
            Imgproc.cvtColor(m, hsv, Imgproc.COLOR_BGR2HSV);
            org.opencv.core.Core.inRange(hsv, new Scalar(98, 120, 60), new Scalar(122, 230, 235), mask);
            m.setTo(new Scalar(18, 90, 230), mask); // lava orange
            mask.release(); hsv.release();
        }
        if (seaCreature) {
            int cx = (int) (width * 0.62), cy = (int) (height * 0.5);
            fill(m, cx - width / 40, cy, width / 20, height / 8, new Scalar(90, 120, 40));
            nametag(m, cx - width / 12, cy - height / 40, "[Lv10] Sea Walker 500/500", true);
        }
        addNoise(m, 6);
        hud(m);
        return m;
    }

    private void combat(Mat m, double t) {
        fill(m, 0, 0, width, (int) (height * 0.42), SKY);
        fill(m, 0, (int) (height * 0.42), width, height, new Scalar(70, 110, 90)); // trampled grass/dirt
        int frame = (int) Math.round(t * 20);
        int[][] mobs = {{30, 52}, {52, 56}, {68, 50}}; // percent x/y of each zombie
        for (int i = 0; i < mobs.length; i++) {
            int x = width * mobs[i][0] / 100, y = height * mobs[i][1] / 100;
            fill(m, x, y, width / 40, height / 7, new Scalar(50, 100, 40));         // body
            fill(m, x, y - height / 30, width / 40, height / 30, new Scalar(60, 140, 60)); // head
            int hp = Math.max(1, 100 - frame * (7 + 3 * i) % 100);
            nametag(m, x - width / 25, y - height / 14, "[Lv5] Zombie " + hp + "/100", true);
        }
        // Damage numbers float up at a different place every frame.
        Random r = new Random(1000 + frame);
        for (int i = 0; i < 2; i++) {
            int x = width * (25 + r.nextInt(45)) / 100, y = height * (25 + r.nextInt(20)) / 100;
            boolean crit = r.nextBoolean();
            text(m, x, y, String.format(Locale.ROOT, "%,d", 200 + r.nextInt(5000)),
                    crit ? new Scalar(0, 170, 255) : new Scalar(255, 255, 255));
        }
        if (t >= 0.5) fill(m, (int) (width * 0.3), (int) (height * 0.03), (int) (width * 0.4), Math.max(4, height / 90),
                new Scalar(200, 60, 255)); // pink boss bar
    }

    private void nametag(Mat m, int x, int y, String label, boolean health) {
        int split = label.lastIndexOf(' ');
        String name = health ? label.substring(0, split + 1) : label;
        text(m, x, y, name, new Scalar(255, 255, 255));
        if (health) {
            int[] base = new int[1];
            double w = Imgproc.getTextSize(name, Imgproc.FONT_HERSHEY_PLAIN, fontScale(), 2, base).width;
            text(m, x + (int) w, y, label.substring(split + 1), new Scalar(85, 255, 85));
            double w2 = Imgproc.getTextSize(label.substring(split + 1), Imgproc.FONT_HERSHEY_PLAIN, fontScale(), 2, base).width;
            text(m, x + (int) (w + w2) + 2, y, "<3", new Scalar(85, 85, 255));
        }
    }

    private double fontScale() { return Math.max(0.8, width / 900.0); }

    /** Minecraft-style text: coloured glyphs with a dark drop shadow. */
    private void text(Mat m, int x, int y, String s, Scalar color) {
        int th = Math.max(1, width / 640);
        int off = Math.max(1, width / 640);
        Imgproc.putText(m, s, new Point(x + off, y + off), Imgproc.FONT_HERSHEY_PLAIN, fontScale(), new Scalar(color.val[0] / 4, color.val[1] / 4, color.val[2] / 4), th + 1);
        Imgproc.putText(m, s, new Point(x, y), Imgproc.FONT_HERSHEY_PLAIN, fontScale(), color, th);
    }

    private void mining(Mat m, double t) {
        fill(m, 0, 0, width, height, STONE);
        int bs = width / 16;
        for (int by = 0; by < height; by += bs) {
            for (int bx = 0; bx < width; bx += bs) {
                int shade = rnd.nextInt(30) - 15;
                fill(m, bx, by, bs - 1, bs - 1, new Scalar(125 + shade, 125 + shade, 125 + shade));
            }
        }
        fill(m, bs * 2, bs * 2, bs * 2, bs * 2, RUBY);
        fill(m, bs * 11, bs, bs * 2, bs * 3, AMETHYST);
        fill(m, bs * 5, bs * 6, bs * 3, bs, MITHRIL);
        fill(m, bs, bs * 6, bs * 2, bs, MITHRIL);
        // Block being broken at the crosshair: cracks spread with t.
        int cx = width / 2, cy = height / 2;
        int cracks = (int) (t * 12);
        Random cr = new Random(42);
        for (int i = 0; i < cracks; i++) {
            Imgproc.line(m, new Point(cx - bs / 2.0 + cr.nextInt(bs), cy - bs / 2.0 + cr.nextInt(bs)),
                    new Point(cx - bs / 2.0 + cr.nextInt(bs), cy - bs / 2.0 + cr.nextInt(bs)), new Scalar(30, 30, 30), 3);
        }
    }

    private void farming(Mat m, double t) {
        fill(m, 0, 0, width, (int) (height * 0.25), SKY);
        int top = (int) (height * 0.25);
        int row = Math.max(6, height / 24);
        for (int y = top, i = 0; y < height; y += row, i++) {
            Scalar c = switch (i % 3) { case 0 -> WHEAT; case 1 -> STEM; default -> FARMLAND; };
            fill(m, 0, y, width, row, c);
        }
        if (t > 0) { // harvested area grows from the crosshair outward
            int hw = (int) (width * 0.35 * t), hh = (int) (height * 0.4 * t);
            fill(m, width / 2 - hw / 2, height / 2 - hh / 2, hw, hh, FARMLAND);
        }
    }

    private void idle(Mat m) {
        fill(m, 0, 0, width, (int) (height * 0.45), SKY);
        fill(m, 0, (int) (height * 0.45), width, height, GRASS);
        fill(m, (int) (width * 0.4), (int) (height * 0.45), (int) (width * 0.2), height, PATH);
    }

    private void hud(Mat m) {
        // Hotbar
        int hw = (int) (width * 0.36), hh = (int) (height * 0.06);
        int hx = (width - hw) / 2, hy = height - hh - 4;
        fill(m, hx, hy, hw, hh, new Scalar(60, 60, 60));
        for (int i = 0; i < 9; i++) Imgproc.rectangle(m, new Rect(hx + i * hw / 9, hy, hw / 9, hh), new Scalar(100, 100, 100), 2);
        // Scoreboard: translucent dark panel with white text and drop shadow.
        int sx = (int) (width * 0.84), sy = (int) (height * 0.3);
        fill(m, sx, sy, width - sx - 2, (int) (height * 0.3), new Scalar(30, 30, 30));
        for (int i = 0; i < 6; i++) {
            Point p = new Point(sx + 6, sy + 18 + i * 16);
            Imgproc.putText(m, "Line " + i, new Point(p.x + 1, p.y + 1), Imgproc.FONT_HERSHEY_PLAIN, 0.9, new Scalar(20, 20, 20), 1);
            Imgproc.putText(m, "Line " + i, p, Imgproc.FONT_HERSHEY_PLAIN, 0.9, new Scalar(255, 255, 255), 1);
        }
    }

    private void fill(Mat m, int x, int y, int w, int h, Scalar c) {
        int x0 = Math.max(0, x), y0 = Math.max(0, y);
        int x1 = Math.min(m.cols(), x + w), y1 = Math.min(m.rows(), y + h);
        if (x1 > x0 && y1 > y0) Imgproc.rectangle(m, new Point(x0, y0), new Point(x1 - 1, y1 - 1), c, -1);
    }

    private void addNoise(Mat m, int amplitude) {
        Mat noise = new Mat(m.size(), m.type());
        org.opencv.core.Core.randu(noise, 0, amplitude);
        org.opencv.core.Core.add(m, noise, m);
        noise.release();
    }

    /** Writes a labelled folder structure (&lt;out&gt;/&lt;activity&gt;/NNN.png) of animated sequences. */
    public static void writeSamples(Path out, int framesPerActivity) throws IOException {
        SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 7);
        for (Activity a : new Activity[]{Activity.COMBAT, Activity.MINING, Activity.FISHING, Activity.FARMING, Activity.IDLE}) {
            Path dir = out.resolve(a.name().toLowerCase(Locale.ROOT));
            Files.createDirectories(dir);
            for (int i = 0; i < framesPerActivity; i++) {
                double t = framesPerActivity <= 1 ? 0 : (double) i / (framesPerActivity - 1);
                Mat img = g.render(a, t);
                Imgcodecs.imwrite(dir.resolve(String.format("%03d.png", i)).toString(), img);
                img.release();
            }
        }
    }
}
