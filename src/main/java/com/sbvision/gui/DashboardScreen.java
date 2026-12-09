package com.sbvision.gui;

import com.sbvision.SkyBlockMod;
import com.sbvision.brain.AiBrain;
import com.sbvision.strategy.Objective;
import com.sbvision.strategy.Strategy;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.text.Text;

import java.util.List;

/**
 * In-game dashboard screen showing AI status, strategies, market data, and controls.
 */
public class DashboardScreen extends Screen {
    private static final int BG = 0xCC101020;
    private static final int PANEL = 0xCC1A1A30;
    private static final int ACCENT = 0xFF55AAFF;

    public DashboardScreen() {
        super(Text.literal("SkyBlock AI Dashboard"));
    }

    @Override
    protected void init() {
        var mod = SkyBlockMod.getInstance();
        int centerX = width / 2;
        int y = height / 2 - 80;

        // Start/Stop brain button
        addDrawableChild(ButtonWidget.builder(
                Text.literal(mod.brain().state() == AiBrain.State.RUNNING ? "Stop Brain" : "Start Brain"),
                btn -> {
                    if (mod.brain().state() == AiBrain.State.RUNNING) {
                        mod.brain().stop();
                        mod.playerController().stopAll();
                        btn.setMessage(Text.literal("Start Brain"));
                    } else {
                        mod.brain().start();
                        btn.setMessage(Text.literal("Stop Brain"));
                    }
                }).dimensions(centerX - 75, y, 150, 20).build());

        y += 25;

        // Objective selector
        addDrawableChild(CyclingButtonWidget.builder(
                        (Objective obj) -> Text.literal(obj.name().replace('_', ' ')))
                .values(Objective.values())
                .initially(mod.brain().objective())
                .build(centerX - 75, y, 150, 20,
                        Text.literal("Objective"),
                        (btn, obj) -> mod.brain().setObjective(obj)));

        y += 25;

        // Auto-action buttons
        addDrawableChild(ButtonWidget.builder(Text.literal("Auto Mine"), btn -> {
            var pc = mod.playerController();
            if (pc.isAutoMining()) { pc.stopMining(); btn.setMessage(Text.literal("Auto Mine")); }
            else { pc.startMining(); btn.setMessage(Text.literal("Stop Mining")); }
        }).dimensions(centerX - 115, y, 70, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Auto Fish"), btn -> {
            var pc = mod.playerController();
            if (pc.isAutoFishing()) { pc.stopFishing(); btn.setMessage(Text.literal("Auto Fish")); }
            else { pc.startFishing(); btn.setMessage(Text.literal("Stop Fishing")); }
        }).dimensions(centerX - 35, y, 70, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Auto Farm"), btn -> {
            var pc = mod.playerController();
            if (pc.isAutoFarming()) { pc.stopFarming(); btn.setMessage(Text.literal("Auto Farm")); }
            else { pc.startFarming(); btn.setMessage(Text.literal("Stop Farming")); }
        }).dimensions(centerX + 45, y, 70, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // Background
        context.fill(0, 0, width, height, BG);

        var mod = SkyBlockMod.getInstance();
        int centerX = width / 2;
        int panelW = 280;
        int panelX = centerX - panelW / 2;

        // Title
        context.drawCenteredTextWithShadow(textRenderer,
                "§b§lSkyBlock AI Dashboard", centerX, 10, 0xFFFFFF);

        // Status panel
        int y = height / 2 + 10;
        context.fill(panelX, y, panelX + panelW, y + 100, PANEL);

        y += 5;
        AiBrain brain = mod.brain();
        String state = switch (brain.state()) {
            case RUNNING -> "§aRUNNING";
            case PAUSED -> "§ePAUSED";
            case ERROR -> "§cERROR";
            default -> "§7IDLE";
        };
        context.drawTextWithShadow(textRenderer, "State: " + state, panelX + 5, y, 0xAAAAAA);
        y += 12;

        Strategy strat = brain.currentStrategy();
        if (strat != null && !strat.name().equals("idle")) {
            context.drawTextWithShadow(textRenderer,
                    "Strategy: §f" + strat.name(), panelX + 5, y, 0xAAAAAA);
            y += 12;
            context.drawTextWithShadow(textRenderer,
                    String.format("Est: §6%,.0f §7coins/hr", strat.estimatedCoinsPerHour()),
                    panelX + 5, y, 0xAAAAAA);
            y += 12;
            context.drawTextWithShadow(textRenderer,
                    "Confidence: §f" + String.format("%.0f%%", strat.confidence() * 100),
                    panelX + 5, y, 0xAAAAAA);
        } else {
            context.drawTextWithShadow(textRenderer, "Strategy: §7idle", panelX + 5, y, 0xAAAAAA);
        }
        y += 12;

        var gs = mod.gameState();
        context.drawTextWithShadow(textRenderer,
                "Location: §a" + gs.currentArea(), panelX + 5, y, 0xAAAAAA);
        y += 12;
        context.drawTextWithShadow(textRenderer,
                String.format("Purse: §6%,.0f", gs.purseCoins()), panelX + 5, y, 0xAAAAAA);
        y += 12;
        context.drawTextWithShadow(textRenderer,
                "Decisions: §f" + mod.memory().totalDecisions(), panelX + 5, y, 0xAAAAAA);

        // Top strategies
        y += 20;
        context.drawTextWithShadow(textRenderer, "§bTop Strategies:", panelX + 5, y, 0xFFFFFF);
        y += 12;
        List<Strategy> strategies = mod.strategyManager().evaluate(
                brain.objective(), gs.currentSituation());
        int shown = 0;
        for (Strategy s : strategies) {
            if (shown >= 5) break;
            context.drawTextWithShadow(textRenderer,
                    String.format("§f%s §6%,.0f/hr §7(%.0f%%)",
                            truncate(s.name(), 20), s.estimatedCoinsPerHour(), s.confidence() * 100),
                    panelX + 5, y, 0xAAAAAA);
            y += 10;
            shown++;
        }

        // Render buttons on top
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static String truncate(String s, int max) {
        return s.length() > max ? s.substring(0, max - 2) + ".." : s;
    }
}
