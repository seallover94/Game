package com.sbvision.gui.widget;

import com.sbvision.gui.Theme;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/**
 * A compact stat display card: title, big value, subtitle.
 * Used for coins/hr, XP/hr, etc.
 */
public record StatCard(String title, String value, String subtitle, int accentColor) {

    public void render(DrawContext ctx, TextRenderer text, int x, int y, int w, int h) {
        Theme.accentCard(ctx, x, y, w, h, accentColor);

        int pad = 6;
        // Title (small, muted)
        ctx.drawTextWithShadow(text, title, x + pad, y + pad, Theme.TEXT_SECONDARY);

        // Value (large)
        ctx.drawTextWithShadow(text, value, x + pad, y + pad + 12, Theme.TEXT_PRIMARY);

        // Subtitle
        if (subtitle != null && !subtitle.isEmpty()) {
            ctx.drawTextWithShadow(text, subtitle, x + pad, y + pad + 24, Theme.TEXT_MUTED);
        }
    }
}
