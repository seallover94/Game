package com.sbvision.gui;

import net.minecraft.client.gui.DrawContext;

/**
 * Lunar/Badlion-inspired dark theme with clean color palette and drawing helpers.
 */
public final class Theme {

    // ── Core palette ──
    public static final int BG_DARK       = 0xFF0D0D1A;
    public static final int BG_SIDEBAR    = 0xFF111128;
    public static final int BG_CARD       = 0xFF1A1A35;
    public static final int BG_CARD_HOVER = 0xFF222248;
    public static final int BG_INPUT      = 0xFF13132A;
    public static final int BORDER        = 0xFF2A2A50;
    public static final int BORDER_ACCENT = 0xFF4466FF;

    // ── Text ──
    public static final int TEXT_PRIMARY   = 0xFFEEEEFF;
    public static final int TEXT_SECONDARY = 0xFF8888AA;
    public static final int TEXT_MUTED     = 0xFF555577;
    public static final int TEXT_ACCENT    = 0xFF66AAFF;

    // ── Accents ──
    public static final int ACCENT_BLUE    = 0xFF4488FF;
    public static final int ACCENT_CYAN    = 0xFF44DDFF;
    public static final int ACCENT_GREEN   = 0xFF44FF88;
    public static final int ACCENT_YELLOW  = 0xFFFFCC44;
    public static final int ACCENT_RED     = 0xFFFF4466;
    public static final int ACCENT_PURPLE  = 0xFF8844FF;

    // ── Toggle ──
    public static final int TOGGLE_ON_BG   = 0xFF2255CC;
    public static final int TOGGLE_ON_DOT  = 0xFFFFFFFF;
    public static final int TOGGLE_OFF_BG  = 0xFF333355;
    public static final int TOGGLE_OFF_DOT = 0xFF888899;

    // ── Gradient endpoints ──
    public static final int GRAD_START = 0xFF2244AA;
    public static final int GRAD_END   = 0xFF6622CC;

    // ── Sizes ──
    public static final int SIDEBAR_W   = 48;
    public static final int HEADER_H    = 32;
    public static final int CARD_PAD    = 8;
    public static final int LINE_H      = 12;
    public static final int SECTION_GAP = 6;

    private Theme() {}

    // ── Drawing helpers ──

    /** Draws a rounded-looking rectangle (1px corner cut). */
    public static void roundedRect(DrawContext ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x + 1, y, x + w - 1, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** Card with border. */
    public static void card(DrawContext ctx, int x, int y, int w, int h) {
        roundedRect(ctx, x, y, w, h, BG_CARD);
        // Top accent line
        ctx.fill(x + 1, y, x + w - 1, y + 1, BORDER);
    }

    /** Card with colored accent top border. */
    public static void accentCard(DrawContext ctx, int x, int y, int w, int h, int accentColor) {
        roundedRect(ctx, x, y, w, h, BG_CARD);
        ctx.fill(x + 1, y, x + w - 1, y + 2, accentColor);
    }

    /** Horizontal separator line. */
    public static void separator(DrawContext ctx, int x, int y, int w) {
        ctx.fill(x, y, x + w, y + 1, BORDER);
    }

    /** Progress bar. */
    public static void progressBar(DrawContext ctx, int x, int y, int w, int h, double progress, int barColor) {
        roundedRect(ctx, x, y, w, h, BG_INPUT);
        int filled = (int) (w * Math.max(0, Math.min(1, progress)));
        if (filled > 2) {
            roundedRect(ctx, x, y, filled, h, barColor);
        }
    }

    /** Toggle switch (28x14). */
    public static void toggle(DrawContext ctx, int x, int y, boolean on) {
        int w = 28, h = 14;
        int bg = on ? TOGGLE_ON_BG : TOGGLE_OFF_BG;
        int dot = on ? TOGGLE_ON_DOT : TOGGLE_OFF_DOT;
        roundedRect(ctx, x, y, w, h, bg);
        int dotX = on ? x + w - 12 : x + 2;
        roundedRect(ctx, dotX, y + 2, 10, 10, dot);
    }

    /** Status dot (6x6). */
    public static void statusDot(DrawContext ctx, int x, int y, int color) {
        ctx.fill(x + 1, y, x + 5, y + 6, color);
        ctx.fill(x, y + 1, x + 6, y + 5, color);
    }

    /** Horizontal gradient (approximated with vertical slices). */
    public static void gradient(DrawContext ctx, int x, int y, int w, int h, int colorStart, int colorEnd) {
        int steps = Math.min(w, 32);
        int sliceW = w / steps;
        for (int i = 0; i < steps; i++) {
            float t = (float) i / steps;
            int color = lerpColor(colorStart, colorEnd, t);
            int sx = x + i * sliceW;
            int sw = (i == steps - 1) ? (x + w - sx) : sliceW;
            ctx.fill(sx, y, sx + sw, y + h, color);
        }
    }

    /** Sidebar icon button background. */
    public static void sidebarButton(DrawContext ctx, int x, int y, int size, boolean selected) {
        if (selected) {
            roundedRect(ctx, x + 4, y + 2, size - 8, size - 4, ACCENT_BLUE);
        }
    }

    private static int lerpColor(int a, int b, float t) {
        int aA = (a >> 24) & 0xFF, aR = (a >> 16) & 0xFF, aG = (a >> 8) & 0xFF, aB = a & 0xFF;
        int bA = (b >> 24) & 0xFF, bR = (b >> 16) & 0xFF, bG = (b >> 8) & 0xFF, bB = b & 0xFF;
        return ((int) (aA + (bA - aA) * t) << 24) |
               ((int) (aR + (bR - aR) * t) << 16) |
               ((int) (aG + (bG - aG) * t) << 8) |
               ((int) (aB + (bB - aB) * t));
    }
}
