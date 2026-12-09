package com.sbvision.mod;

import com.sbvision.SkyBlockMod;
import com.sbvision.brain.AiBrain;
import com.sbvision.strategy.Strategy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.DeltaTracker;

/**
 * Renders the SkyBlock AI HUD overlay in the top-left corner.
 * Shows brain state, current strategy, coins/hr, and location.
 */
public class HudOverlay {
    private final SkyBlockMod mod;
    private boolean visible = true;

    public HudOverlay(SkyBlockMod mod) {
        this.mod = mod;
    }

    public void render(GuiGraphics context, DeltaTracker tickCounter) {
        if (!visible) return;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.options.hideGui) return;

        Font textRenderer = client.font;
        int x = 4;
        int y = 4;
        int lineHeight = 10;
        int bgColor = 0x80000000;

        AiBrain brain = mod.brain();
        GameStateReader gs = mod.gameState();

        // Background panel
        int panelWidth = 160;
        int panelHeight = lineHeight * 6 + 8;
        context.fill(x - 2, y - 2, x + panelWidth, y + panelHeight, bgColor);

        // Title
        context.drawString(textRenderer, "§b§lSkyBlock AI", x, y, 0xFFFFFF, true);
        y += lineHeight;

        // Brain state
        String stateColor = switch (brain.state()) {
            case RUNNING -> "§a";
            case PAUSED -> "§e";
            case ERROR -> "§c";
            default -> "§7";
        };
        context.drawString(textRenderer, "Brain: " + stateColor + brain.state().name(), x, y, 0xAAAAAA, true);
        y += lineHeight;

        // Current strategy
        Strategy strat = brain.currentStrategy();
        if (strat != null && !strat.name().equals("idle")) {
            context.drawString(textRenderer, "Strat: §f" + truncate(strat.name(), 18), x, y, 0xAAAAAA, true);
            y += lineHeight;
            context.drawString(textRenderer, String.format("Est: §6%.0f§7 coins/hr", strat.estimatedCoinsPerHour()),
                    x, y, 0xAAAAAA, true);
        } else {
            context.drawString(textRenderer, "Strat: §7idle", x, y, 0xAAAAAA, true);
            y += lineHeight;
        }
        y += lineHeight;

        // Location
        String area = gs.currentArea();
        if (!area.isEmpty()) {
            context.drawString(textRenderer, "Area: §a" + truncate(area, 20), x, y, 0xAAAAAA, true);
        }
        y += lineHeight;

        // Purse
        context.drawString(textRenderer, String.format("Purse: §6%,.0f", gs.purseCoins()), x, y, 0xAAAAAA, true);
    }

    private static String truncate(String s, int max) {
        return s.length() > max ? s.substring(0, max - 2) + ".." : s;
    }

    public void toggle() { visible = !visible; }
    public boolean isVisible() { return visible; }
}
