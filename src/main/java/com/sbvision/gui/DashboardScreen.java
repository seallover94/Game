package com.sbvision.gui;

import com.sbvision.SkyBlockMod;
import com.sbvision.brain.AiBrain;
import com.sbvision.gui.widget.StatCard;
import com.sbvision.gui.widget.ToggleWidget;
import com.sbvision.market.BazaarFlipper;
import com.sbvision.strategy.Objective;
import com.sbvision.strategy.Strategy;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.text.Text;

import java.util.List;

/**
 * Full-featured dashboard with Lunar/Badlion-style dark UI.
 * Sidebar navigation, stat cards, strategy list, toggles, and market view.
 */
public class DashboardScreen extends Screen {

    private enum Tab { OVERVIEW, STRATEGIES, MARKET, AUTOMATION, STATS }

    private Tab currentTab = Tab.OVERVIEW;
    private int contentX, contentY, contentW, contentH;

    public DashboardScreen() {
        super(Text.literal("SkyBlock AI"));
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
            addDrawableChild(ButtonWidget.builder(Text.literal(labels[i]), btn -> {
                currentTab = tab;
                clearAndInit();
            }).dimensions(px + 4, y + i * (btnH + 2), Theme.SIDEBAR_W - 8, btnH).build());
        }
    }

    private void addContentWidgets() {
        var mod = SkyBlockMod.getInstance();
        int x = contentX;
        int y = contentY + contentH - 26;

        switch (currentTab) {
            case OVERVIEW -> {
                addDrawableChild(ButtonWidget.builder(
                        Text.literal(mod.brain().state() == AiBrain.State.RUNNING ? "Stop Brain" : "Start Brain"),
                        btn -> {
                            if (mod.brain().state() == AiBrain.State.RUNNING) {
                                mod.brain().stop();
                                btn.setMessage(Text.literal("Start Brain"));
                            } else {
                                mod.brain().start();
                                btn.setMessage(Text.literal("Stop Brain"));
                            }
                        }).dimensions(x, y, 100, 20).build());

                addDrawableChild(CyclingButtonWidget.builder(
                                (Objective obj) -> Text.literal(obj.name().replace('_', ' ')))
                        .values(Objective.values())
                        .initially(mod.brain().objective())
                        .build(x + 108, y, 140, 20,
                                Text.literal("Objective"),
                                (btn, obj) -> mod.brain().setObjective(obj)));
            }
            case AUTOMATION -> {
                int ty = contentY + 8;
                addDrawableChild(new ToggleWidget(x, ty, "Auto Mining", mod.playerController().isAutoMining(),
                        on -> { if (on) mod.playerController().startMining(); else mod.playerController().stopMining(); }));
                addDrawableChild(new ToggleWidget(x, ty + 24, "Auto Fishing", mod.playerController().isAutoFishing(),
                        on -> { if (on) mod.playerController().startFishing(); else mod.playerController().stopFishing(); }));
                addDrawableChild(new ToggleWidget(x, ty + 48, "Auto Farming", mod.playerController().isAutoFarming(),
                        on -> { if (on) mod.playerController().startFarming(); else mod.playerController().stopFarming(); }));
                addDrawableChild(new ToggleWidget(x, ty + 72, "Live Prices", false,
                        on -> { if (on) mod.market().startLiveFetching(); else mod.market().stopLiveFetching(); }));
                addDrawableChild(ButtonWidget.builder(Text.literal("Stop All"), btn -> {
                    mod.playerController().stopAll();
                    clearAndInit();
                }).dimensions(x, ty + 100, 80, 20).build());
            }
            default -> {}
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        var mod = SkyBlockMod.getInstance();
        int panelW = Math.min(width - 20, 420);
        int panelH = Math.min(height - 20, 320);
        int px = (width - panelW) / 2;
        int py = (height - panelH) / 2;

        // ── Dim background ──
        ctx.fill(0, 0, width, height, 0xAA000000);

        // ── Main panel ──
        Theme.roundedRect(ctx, px, py, panelW, panelH, Theme.BG_DARK);

        // ── Sidebar ──
        Theme.roundedRect(ctx, px, py, Theme.SIDEBAR_W, panelH, Theme.BG_SIDEBAR);
        // Sidebar accent line
        ctx.fill(px + Theme.SIDEBAR_W, py + 4, px + Theme.SIDEBAR_W + 1, py + panelH - 4, Theme.BORDER);

        // ── Header gradient ──
        Theme.gradient(ctx, px + Theme.SIDEBAR_W + 1, py, panelW - Theme.SIDEBAR_W - 1, Theme.HEADER_H,
                Theme.GRAD_START, Theme.GRAD_END);

        // Title
        ctx.drawTextWithShadow(textRenderer, "§lSkyBlock AI", px + Theme.SIDEBAR_W + 10, py + 11,
                Theme.TEXT_PRIMARY);
        // Tab name
        ctx.drawTextWithShadow(textRenderer, " §7" + currentTab.name(), px + Theme.SIDEBAR_W + 85, py + 11,
                Theme.TEXT_MUTED);

        // ── Status indicator in header ──
        int dotColor = switch (mod.brain().state()) {
            case RUNNING -> Theme.ACCENT_GREEN;
            case PAUSED -> Theme.ACCENT_YELLOW;
            case ERROR -> Theme.ACCENT_RED;
            default -> Theme.TEXT_MUTED;
        };
        Theme.statusDot(ctx, px + panelW - 16, py + 13, dotColor);

        // ── Content area ──
        switch (currentTab) {
            case OVERVIEW -> renderOverview(ctx, mod);
            case STRATEGIES -> renderStrategies(ctx, mod);
            case MARKET -> renderMarket(ctx, mod);
            case AUTOMATION -> {} // widgets handle it
            case STATS -> renderStats(ctx, mod);
        }

        super.render(ctx, mouseX, mouseY, delta);
    }

    private void renderOverview(DrawContext ctx, SkyBlockMod mod) {
        int x = contentX, y = contentY;
        int cardW = (contentW - 8) / 2;
        int cardH = 42;
        var gs = mod.gameState();
        AiBrain brain = mod.brain();
        Strategy strat = brain.currentStrategy();

        // ── Stat cards row ──
        new StatCard("COINS/HR",
                strat != null ? String.format("%,.0f", strat.estimatedCoinsPerHour()) : "—",
                strat != null ? strat.name() : "idle",
                Theme.ACCENT_BLUE
        ).render(ctx, textRenderer, x, y, cardW, cardH);

        new StatCard("PURSE",
                String.format("%,.0f", gs.purseCoins()),
                gs.currentArea().isEmpty() ? "Unknown" : gs.currentArea(),
                Theme.ACCENT_CYAN
        ).render(ctx, textRenderer, x + cardW + 8, y, cardW, cardH);

        y += cardH + 6;

        new StatCard("BRAIN",
                brain.state().name(),
                "Objective: " + brain.objective().name().replace('_', ' '),
                brain.state() == AiBrain.State.RUNNING ? Theme.ACCENT_GREEN : Theme.TEXT_MUTED
        ).render(ctx, textRenderer, x, y, cardW, cardH);

        new StatCard("DECISIONS",
                String.valueOf(mod.memory().totalDecisions()),
                "Learning: " + mod.learning().totalSamples() + " samples",
                Theme.ACCENT_PURPLE
        ).render(ctx, textRenderer, x + cardW + 8, y, cardW, cardH);

        y += cardH + 10;

        // ── Confidence bar ──
        double confidence = strat != null ? strat.confidence() : 0;
        ctx.drawTextWithShadow(textRenderer, "Confidence", x, y, Theme.TEXT_SECONDARY);
        ctx.drawTextWithShadow(textRenderer, String.format("%.0f%%", confidence * 100),
                x + contentW - 24, y, Theme.TEXT_ACCENT);
        y += 10;
        Theme.progressBar(ctx, x, y, contentW, 6, confidence, Theme.ACCENT_BLUE);

        y += 16;

        // ── Recent activity ──
        ctx.drawTextWithShadow(textRenderer, "Activity: " + gs.detectedActivity().name(), x, y, Theme.TEXT_SECONDARY);
    }

    private void renderStrategies(DrawContext ctx, SkyBlockMod mod) {
        int x = contentX, y = contentY;
        AiBrain brain = mod.brain();

        ctx.drawTextWithShadow(textRenderer, "Top Strategies", x, y, Theme.TEXT_ACCENT);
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

            // Row background
            if (isActive) {
                Theme.roundedRect(ctx, x, y, contentW, 24, Theme.BG_CARD_HOVER);
                ctx.fill(x, y, x + 2, y + 24, Theme.ACCENT_BLUE);
            }

            // Name
            ctx.drawTextWithShadow(textRenderer, truncate(s.name(), 22), x + 6, y + 3, Theme.TEXT_PRIMARY);

            // Activity badge
            int badgeColor = switch (s.activity()) {
                case MINING -> Theme.ACCENT_CYAN;
                case FISHING -> Theme.ACCENT_BLUE;
                case FARMING -> Theme.ACCENT_GREEN;
                case COMBAT -> Theme.ACCENT_RED;
                default -> Theme.TEXT_MUTED;
            };
            Theme.statusDot(ctx, x + contentW - 80, y + 5, badgeColor);
            ctx.drawTextWithShadow(textRenderer, s.activity().name(), x + contentW - 72, y + 3, Theme.TEXT_MUTED);

            // Coins/hr
            ctx.drawTextWithShadow(textRenderer,
                    String.format("%,.0f/hr", s.estimatedCoinsPerHour()),
                    x + 6, y + 13, Theme.ACCENT_YELLOW);

            // Confidence bar
            int barX = x + contentW - 50;
            Theme.progressBar(ctx, barX, y + 15, 44, 4, s.confidence(), Theme.ACCENT_BLUE);

            y += 26;
            shown++;
        }
    }

    private void renderMarket(DrawContext ctx, SkyBlockMod mod) {
        int x = contentX, y = contentY;

        ctx.drawTextWithShadow(textRenderer, "Bazaar Flip Opportunities", x, y, Theme.TEXT_ACCENT);
        y += 14;
        Theme.separator(ctx, x, y, contentW);
        y += 6;

        // Column headers
        ctx.drawTextWithShadow(textRenderer, "Item", x, y, Theme.TEXT_MUTED);
        ctx.drawTextWithShadow(textRenderer, "Spread", x + contentW / 2, y, Theme.TEXT_MUTED);
        ctx.drawTextWithShadow(textRenderer, "Profit/hr", x + contentW - 55, y, Theme.TEXT_MUTED);
        y += 12;
        Theme.separator(ctx, x, y - 2, contentW);

        var flipper = new BazaarFlipper(mod.market());
        flipper.setBudget(1_000_000);
        flipper.setMinProfitMargin(0.01);
        flipper.setMinVolumePerDay(100);

        List<BazaarFlipper.FlipOpportunity> flips = flipper.topFlips(10);
        for (var flip : flips) {
            if (y + 12 > contentY + contentH) break;

            ctx.drawTextWithShadow(textRenderer, truncate(flip.itemId(), 16), x, y, Theme.TEXT_PRIMARY);
            ctx.drawTextWithShadow(textRenderer,
                    String.format("%.1f (%.0f%%)", flip.spread(), flip.marginPercent() * 100),
                    x + contentW / 2, y, Theme.ACCENT_GREEN);
            ctx.drawTextWithShadow(textRenderer,
                    String.format("%,.0f", flip.estimatedProfitPerHour()),
                    x + contentW - 55, y, Theme.ACCENT_YELLOW);
            y += 11;
        }

        if (flips.isEmpty()) {
            ctx.drawTextWithShadow(textRenderer, "No profitable flips found", x, y, Theme.TEXT_MUTED);
        }
    }

    private void renderStats(DrawContext ctx, SkyBlockMod mod) {
        int x = contentX, y = contentY;

        ctx.drawTextWithShadow(textRenderer, "Session Statistics", x, y, Theme.TEXT_ACCENT);
        y += 14;
        Theme.separator(ctx, x, y, contentW);
        y += 6;

        // Mining
        var mStats = mod.mining().getStats();
        ctx.drawTextWithShadow(textRenderer, "Mining", x, y, Theme.ACCENT_CYAN);
        y += 11;
        ctx.drawTextWithShadow(textRenderer,
                String.format("  Coins/hr: %s  |  XP/hr: %s", mStats.get("coinsPerHour"), mStats.get("xpPerHour")),
                x, y, Theme.TEXT_SECONDARY);
        y += 14;

        // Fishing
        var fStats = mod.fishing().getStats();
        ctx.drawTextWithShadow(textRenderer, "Fishing", x, y, Theme.ACCENT_BLUE);
        y += 11;
        ctx.drawTextWithShadow(textRenderer,
                String.format("  Coins/hr: %s  |  XP/hr: %s", fStats.get("coinsPerHour"), fStats.get("xpPerHour")),
                x, y, Theme.TEXT_SECONDARY);
        y += 14;

        // Farming
        var faStats = mod.farming().getStats();
        ctx.drawTextWithShadow(textRenderer, "Farming", x, y, Theme.ACCENT_GREEN);
        y += 11;
        ctx.drawTextWithShadow(textRenderer,
                String.format("  Coins/hr: %s  |  XP/hr: %s", faStats.get("coinsPerHour"), faStats.get("xpPerHour")),
                x, y, Theme.TEXT_SECONDARY);
        y += 18;

        // Learning
        ctx.drawTextWithShadow(textRenderer, "Learning Engine", x, y, Theme.ACCENT_PURPLE);
        y += 11;
        ctx.drawTextWithShadow(textRenderer,
                "  Samples: " + mod.learning().totalSamples(), x, y, Theme.TEXT_SECONDARY);
        y += 11;

        var adjustments = mod.learning().allConfidenceAdjustments();
        for (var entry : adjustments.entrySet()) {
            if (y + 11 > contentY + contentH) break;
            int color = entry.getValue() >= 1.0 ? Theme.ACCENT_GREEN : Theme.ACCENT_RED;
            ctx.drawTextWithShadow(textRenderer,
                    String.format("  %s: %.2fx", truncate(entry.getKey(), 18), entry.getValue()),
                    x, y, color);
            y += 11;
        }
    }

    @Override
    public boolean shouldPause() { return false; }

    private void clearAndInit() {
        clearChildren();
        init();
    }

    private static String truncate(String s, int max) {
        return s.length() > max ? s.substring(0, max - 2) + ".." : s;
    }
}
