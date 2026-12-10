package com.sbvision.gui;

import com.sbvision.SkyBlockMod;
import com.sbvision.brain.AiBrain;
import com.sbvision.gui.widget.StatCard;
import com.sbvision.gui.widget.ToggleWidget;
import com.sbvision.market.BazaarFlipper;
import com.sbvision.strategy.Objective;
import com.sbvision.strategy.Strategy;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.List;

public class DashboardScreen extends Screen {

    private enum Tab { OVERVIEW, STRATEGIES, MARKET, AUTOMATION, STATS }

    private Tab currentTab = Tab.OVERVIEW;
    private int contentX, contentY, contentW, contentH;

    public DashboardScreen() {
        super(Component.literal("SkyBlock AI"));
    }

    @Override
    protected void init() {
        int panelW = Math.min(width - 20, 420);
        int panelH = Math.min(height - 20, 320);
        int panelX = (width - panelW) / 2;
        int panelY = (height - panelH) / 2;

        contentX = panelX + Theme.SIDEBAR_W + 8;
        contentY = panelY + Theme.HEADER_H + 4;
        contentW = panelW - Theme.SIDEBAR_W - 16;
        contentH = panelH - Theme.HEADER_H - 12;

        addTabButtons(panelX, panelY, panelH);
        addContentWidgets();
    }

    private void addTabButtons(int px, int py, int ph) {
        String[] labels = { "Home", "Strat", "Market", "Auto", "Stats" };
        Tab[] tabs = Tab.values();
        int btnH = 32;
        int y = py + Theme.HEADER_H + 8;

        for (int i = 0; i < tabs.length; i++) {
            final Tab tab = tabs[i];
            addRenderableWidget(Button.builder(Component.literal(labels[i]), btn -> {
                currentTab = tab;
                clearAndInit();
            }).bounds(px + 4, y + i * (btnH + 2), Theme.SIDEBAR_W - 8, btnH).build());
        }
    }

    private void addContentWidgets() {
        var mod = SkyBlockMod.getInstance();
        int x = contentX;
        int y = contentY + contentH - 26;

        switch (currentTab) {
            case OVERVIEW -> {
                addRenderableWidget(Button.builder(
                        Component.literal(mod.brain().state() == AiBrain.State.RUNNING ? "Stop Brain" : "Start Brain"),
                        btn -> {
                            if (mod.brain().state() == AiBrain.State.RUNNING) {
                                mod.brain().stop();
                                btn.setMessage(Component.literal("Start Brain"));
                            } else {
                                mod.brain().start();
                                btn.setMessage(Component.literal("Stop Brain"));
                            }
                        }).bounds(x, y, 100, 20).build());

                // Objective cycling button
                addRenderableWidget(Button.builder(
                        Component.literal("Objective: " + mod.brain().objective().name().replace('_', ' ')),
                        btn -> {
                            Objective[] vals = Objective.values();
                            int idx = (mod.brain().objective().ordinal() + 1) % vals.length;
                            mod.brain().setObjective(vals[idx]);
                            btn.setMessage(Component.literal("Objective: " + vals[idx].name().replace('_', ' ')));
                        }).bounds(x + 108, y, 140, 20).build());
            }
            case AUTOMATION -> {
                int ty = contentY + 8;
                addRenderableWidget(new ToggleWidget(x, ty, "Auto Mining", mod.playerController().isAutoMining(),
                        on -> { if (on) mod.playerController().startMining(); else mod.playerController().stopMining(); }));
                addRenderableWidget(new ToggleWidget(x, ty + 24, "Auto Fishing", mod.playerController().isAutoFishing(),
                        on -> { if (on) mod.playerController().startFishing(); else mod.playerController().stopFishing(); }));
                addRenderableWidget(new ToggleWidget(x, ty + 48, "Auto Farming", mod.playerController().isAutoFarming(),
                        on -> { if (on) mod.playerController().startFarming(); else mod.playerController().stopFarming(); }));
                addRenderableWidget(new ToggleWidget(x, ty + 72, "Live Prices", false,
                        on -> { if (on) mod.market().startLiveFetching(); else mod.market().stopLiveFetching(); }));
                addRenderableWidget(Button.builder(Component.literal("Stop All"), btn -> {
                    mod.playerController().stopAll();
                    clearAndInit();
                }).bounds(x, ty + 100, 80, 20).build());
            }
            default -> {}
        }
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        var mod = SkyBlockMod.getInstance();
        int panelW = Math.min(width - 20, 420);
        int panelH = Math.min(height - 20, 320);
        int px = (width - panelW) / 2;
        int py = (height - panelH) / 2;

        ctx.fill(0, 0, width, height, 0xAA000000);
        Theme.roundedRect(ctx, px, py, panelW, panelH, Theme.BG_DARK);
        Theme.roundedRect(ctx, px, py, Theme.SIDEBAR_W, panelH, Theme.BG_SIDEBAR);
        ctx.fill(px + Theme.SIDEBAR_W, py + 4, px + Theme.SIDEBAR_W + 1, py + panelH - 4, Theme.BORDER);

        Theme.gradient(ctx, px + Theme.SIDEBAR_W + 1, py, panelW - Theme.SIDEBAR_W - 1, Theme.HEADER_H,
                Theme.GRAD_START, Theme.GRAD_END);

        ctx.drawString(font, "§lSkyBlock AI", px + Theme.SIDEBAR_W + 10, py + 11,
                Theme.TEXT_PRIMARY);
        ctx.drawString(font, " §7" + currentTab.name(), px + Theme.SIDEBAR_W + 85, py + 11,
                Theme.TEXT_MUTED);

        int dotColor = switch (mod.brain().state()) {
            case RUNNING -> Theme.ACCENT_GREEN;
            case PAUSED -> Theme.ACCENT_YELLOW;
            case ERROR -> Theme.ACCENT_RED;
            default -> Theme.TEXT_MUTED;
        };
        Theme.statusDot(ctx, px + panelW - 16, py + 13, dotColor);

        switch (currentTab) {
            case OVERVIEW -> renderOverview(ctx, mod);
            case STRATEGIES -> renderStrategies(ctx, mod);
            case MARKET -> renderMarket(ctx, mod);
            case AUTOMATION -> {}
            case STATS -> renderStats(ctx, mod);
        }

        super.render(ctx, mouseX, mouseY, delta);
    }

    private void renderOverview(GuiGraphics ctx, SkyBlockMod mod) {
        int x = contentX, y = contentY;
        int cardW = (contentW - 8) / 2;
        int cardH = 42;
        var gs = mod.gameState();
        AiBrain brain = mod.brain();
        Strategy strat = brain.currentStrategy();

        new StatCard("COINS/HR",
                strat != null ? String.format("%,.0f", strat.estimatedCoinsPerHour()) : "—",
                strat != null ? strat.name() : "idle",
                Theme.ACCENT_BLUE
        ).render(ctx, font, x, y, cardW, cardH);

        new StatCard("PURSE",
                String.format("%,.0f", gs.purseCoins()),
                gs.currentArea().isEmpty() ? "Unknown" : gs.currentArea(),
                Theme.ACCENT_CYAN
        ).render(ctx, font, x + cardW + 8, y, cardW, cardH);

        y += cardH + 6;

        new StatCard("BRAIN",
                brain.state().name(),
                "Objective: " + brain.objective().name().replace('_', ' '),
                brain.state() == AiBrain.State.RUNNING ? Theme.ACCENT_GREEN : Theme.TEXT_MUTED
        ).render(ctx, font, x, y, cardW, cardH);

        new StatCard("DECISIONS",
                String.valueOf(mod.memory().totalDecisions()),
                "Learning: " + mod.learning().totalSamples() + " samples",
                Theme.ACCENT_PURPLE
        ).render(ctx, font, x + cardW + 8, y, cardW, cardH);

        y += cardH + 10;

        double confidence = strat != null ? strat.confidence() : 0;
        ctx.drawString(font, "Confidence", x, y, Theme.TEXT_SECONDARY);
        ctx.drawString(font, String.format("%.0f%%", confidence * 100),
                x + contentW - 24, y, Theme.TEXT_ACCENT);
        y += 10;
        Theme.progressBar(ctx, x, y, contentW, 6, confidence, Theme.ACCENT_BLUE);

        y += 16;
        ctx.drawString(font, "Activity: " + gs.detectedActivity().name(), x, y, Theme.TEXT_SECONDARY);
    }

    private void renderStrategies(GuiGraphics ctx, SkyBlockMod mod) {
        int x = contentX, y = contentY;
        AiBrain brain = mod.brain();

        ctx.drawString(font, "Top Strategies", x, y, Theme.TEXT_ACCENT);
        y += 14;
        Theme.separator(ctx, x, y, contentW);
        y += 4;

        List<Strategy> strategies = mod.strategyManager().evaluate(
                brain.objective(), mod.gameState().currentSituation());

        int shown = 0;
        for (Strategy s : strategies) {
            if (shown >= 8 || y + 28 > contentY + contentH) break;

            boolean isActive = brain.currentStrategy() != null
                    && brain.currentStrategy().name().equals(s.name());

            if (isActive) {
                Theme.roundedRect(ctx, x, y, contentW, 24, Theme.BG_CARD_HOVER);
                ctx.fill(x, y, x + 2, y + 24, Theme.ACCENT_BLUE);
            }

            ctx.drawString(font, truncate(s.name(), 22), x + 6, y + 3, Theme.TEXT_PRIMARY);

            int badgeColor = switch (s.activity()) {
                case MINING -> Theme.ACCENT_CYAN;
                case FISHING -> Theme.ACCENT_BLUE;
                case FARMING -> Theme.ACCENT_GREEN;
                case COMBAT -> Theme.ACCENT_RED;
                default -> Theme.TEXT_MUTED;
            };
            Theme.statusDot(ctx, x + contentW - 80, y + 5, badgeColor);
            ctx.drawString(font, s.activity().name(), x + contentW - 72, y + 3, Theme.TEXT_MUTED);

            ctx.drawString(font,
                    String.format("%,.0f/hr", s.estimatedCoinsPerHour()),
                    x + 6, y + 13, Theme.ACCENT_YELLOW);

            int barX = x + contentW - 50;
            Theme.progressBar(ctx, barX, y + 15, 44, 4, s.confidence(), Theme.ACCENT_BLUE);

            y += 26;
            shown++;
        }
    }

    private void renderMarket(GuiGraphics ctx, SkyBlockMod mod) {
        int x = contentX, y = contentY;

        ctx.drawString(font, "Bazaar Flip Opportunities", x, y, Theme.TEXT_ACCENT);
        y += 14;
        Theme.separator(ctx, x, y, contentW);
        y += 6;

        ctx.drawString(font, "Item", x, y, Theme.TEXT_MUTED);
        ctx.drawString(font, "Spread", x + contentW / 2, y, Theme.TEXT_MUTED);
        ctx.drawString(font, "Profit/hr", x + contentW - 55, y, Theme.TEXT_MUTED);
        y += 12;
        Theme.separator(ctx, x, y - 2, contentW);

        var flipper = new BazaarFlipper(mod.market());
        flipper.setBudget(1_000_000);
        flipper.setMinProfitMargin(0.01);
        flipper.setMinVolumePerDay(100);

        List<BazaarFlipper.FlipOpportunity> flips = flipper.topFlips(10);
        for (var flip : flips) {
            if (y + 12 > contentY + contentH) break;

            ctx.drawString(font, truncate(flip.itemId(), 16), x, y, Theme.TEXT_PRIMARY);
            ctx.drawString(font,
                    String.format("%.1f (%.0f%%)", flip.spread(), flip.marginPercent() * 100),
                    x + contentW / 2, y, Theme.ACCENT_GREEN);
            ctx.drawString(font,
                    String.format("%,.0f", flip.estimatedProfitPerHour()),
                    x + contentW - 55, y, Theme.ACCENT_YELLOW);
            y += 11;
        }

        if (flips.isEmpty()) {
            ctx.drawString(font, "No profitable flips found", x, y, Theme.TEXT_MUTED);
        }
    }

    private void renderStats(GuiGraphics ctx, SkyBlockMod mod) {
        int x = contentX, y = contentY;

        ctx.drawString(font, "Session Statistics", x, y, Theme.TEXT_ACCENT);
        y += 14;
        Theme.separator(ctx, x, y, contentW);
        y += 6;

        var mStats = mod.mining().getStats();
        ctx.drawString(font, "Mining", x, y, Theme.ACCENT_CYAN);
        y += 11;
        ctx.drawString(font,
                String.format("  Coins/hr: %s  |  XP/hr: %s", mStats.get("coinsPerHour"), mStats.get("xpPerHour")),
                x, y, Theme.TEXT_SECONDARY);
        y += 14;

        var fStats = mod.fishing().getStats();
        ctx.drawString(font, "Fishing", x, y, Theme.ACCENT_BLUE);
        y += 11;
        ctx.drawString(font,
                String.format("  Coins/hr: %s  |  XP/hr: %s", fStats.get("coinsPerHour"), fStats.get("xpPerHour")),
                x, y, Theme.TEXT_SECONDARY);
        y += 14;

        var faStats = mod.farming().getStats();
        ctx.drawString(font, "Farming", x, y, Theme.ACCENT_GREEN);
        y += 11;
        ctx.drawString(font,
                String.format("  Coins/hr: %s  |  XP/hr: %s", faStats.get("coinsPerHour"), faStats.get("xpPerHour")),
                x, y, Theme.TEXT_SECONDARY);
        y += 18;

        ctx.drawString(font, "Learning Engine", x, y, Theme.ACCENT_PURPLE);
        y += 11;
        ctx.drawString(font,
                "  Samples: " + mod.learning().totalSamples(), x, y, Theme.TEXT_SECONDARY);
        y += 11;

        var adjustments = mod.learning().allConfidenceAdjustments();
        for (var entry : adjustments.entrySet()) {
            if (y + 11 > contentY + contentH) break;
            int color = entry.getValue() >= 1.0 ? Theme.ACCENT_GREEN : Theme.ACCENT_RED;
            ctx.drawString(font,
                    String.format("  %s: %.2fx", truncate(entry.getKey(), 18), entry.getValue()),
                    x, y, color);
            y += 11;
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private void clearAndInit() {
        clearWidgets();
        init();
    }

    private static String truncate(String s, int max) {
        return s.length() > max ? s.substring(0, max - 2) + ".." : s;
    }
}
