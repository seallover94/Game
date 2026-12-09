package com.sbvision.vision;

import org.opencv.core.Core;
import org.opencv.core.Mat;
import org.opencv.core.Rect;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;

import java.util.ArrayList;
import java.util.List;

/**
 * Locates the standard Minecraft HUD regions (sidebar scoreboard, action bar, chat, title, hotbar)
 * using the default GUI layout and measures text activity in each. Emits change events
 * (e.g. new chat line, title shown) by comparing with the previous frame. Stateful: one per stream.
 */
public final class HudAnalyzer {
    public static final String EVT_CHAT = "HUD_CHAT_MESSAGE";
    public static final String EVT_TITLE = "HUD_TITLE_SHOWN";
    public static final String EVT_ACTION_BAR = "HUD_ACTION_BAR_CHANGED";

    // Relative regions for the default GUI scale. Tweak here if using a non-default layout.
    private static final double[] SCOREBOARD = {0.80, 0.18, 0.20, 0.60};
    private static final double[] ACTION_BAR = {0.25, 0.76, 0.50, 0.08};
    private static final double[] CHAT = {0.0, 0.50, 0.45, 0.38};
    private static final double[] TITLE = {0.15, 0.28, 0.70, 0.20};
    private static final double[] HOTBAR = {0.30, 0.90, 0.40, 0.10};

    private double prevChat = -1, prevTitle = -1, prevAction = -1;

    public HudInfo analyze(Mat hsv) {
        Mat text = textMask(hsv);
        try {
            double sb = density(text, SCOREBOARD);
            double ab = density(text, ACTION_BAR);
            double chat = density(text, CHAT);
            double title = density(text, TITLE);
            boolean hotbar = hotbarVisible(hsv);

            List<String> events = new ArrayList<>(3);
            if (prevChat >= 0 && chat - prevChat > 0.004) events.add(EVT_CHAT);
            if (prevTitle >= 0 && title > 0.01 && title - prevTitle > 0.008) events.add(EVT_TITLE);
            if (prevAction >= 0 && Math.abs(ab - prevAction) > 0.01) events.add(EVT_ACTION_BAR);
            prevChat = chat; prevTitle = title; prevAction = ab;
            return new HudInfo(sb, ab, chat, title, hotbar, List.copyOf(events));
        } finally {
            text.release();
        }
    }

    /** Bright glyph pixels with a dark (shadow) neighbour within 2px. */
    public static Mat textMask(Mat hsv) {
        Mat bright = new Mat(), dark = new Mat(), kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, new Size(3, 3));
        try {
            Core.inRange(hsv, new Scalar(0, 0, 235), new Scalar(180, 255, 255), bright);
            Core.inRange(hsv, new Scalar(0, 0, 0), new Scalar(180, 255, 80), dark);
            Imgproc.dilate(dark, dark, kernel);
            Mat text = new Mat();
            Core.bitwise_and(bright, dark, text);
            return text;
        } finally {
            bright.release(); dark.release(); kernel.release();
        }
    }

    private static double density(Mat mask, double[] rel) {
        Rect r = ColorAnalyzer.relative(mask, rel[0], rel[1], rel[2], rel[3]);
        Mat sub = mask.submat(r);
        try {
            return Core.countNonZero(sub) / (double) (r.width * r.height);
        } finally {
            sub.release();
        }
    }

    /** Hotbar: dark-grey, low-saturation slot frames across the bottom centre. */
    private static boolean hotbarVisible(Mat hsv) {
        Rect r = ColorAnalyzer.relative(hsv, HOTBAR[0], HOTBAR[1], HOTBAR[2], HOTBAR[3]);
        Mat sub = hsv.submat(r), m = new Mat();
        try {
            Core.inRange(sub, new Scalar(0, 0, 20), new Scalar(180, 40, 120), m);
            return Core.countNonZero(m) / (double) (r.width * r.height) > 0.25;
        } finally {
            sub.release(); m.release();
        }
    }

    public void reset() { prevChat = prevTitle = prevAction = -1; }
}
