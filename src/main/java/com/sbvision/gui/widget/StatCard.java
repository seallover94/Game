package com.sbvision.gui.widget;

import com.sbvision.gui.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * A compact stat display card: title, big value, subtitle.
 * Used for coins/hr, XP/hr, etc.
 */
public record StatCard(String title, String value, String subtitle, int accentColor) {

    public void render(GuiGraphics ctx, Font text, int x, int y, int w, int h) {
        Theme.accentCard(ctx, x, y, w, h, accentColor);

        int pad = 6;
        // Title (small, muted)
        ctx.drawString(text, title, x + pad, y + pad, Theme.TEXT_SECONDARY);

        // Value (large)
        ctx.drawString(text, value, x + pad, y + pad + 12, Theme.TEXT_PRIMARY);

        // Subtitle
        if (subtitle != null && !subtitle.isEmpty()) {
            ctx.drawString(text, subtitle, x + pad, y + pad + 24, Theme.TEXT_MUTED);
        }
    }
}
