package com.sbvision.ui.pages;

import com.sbvision.AppContext;
import com.sbvision.intelligence.FarmingIntelligence;
import com.sbvision.intelligence.FishingIntelligence;
import com.sbvision.intelligence.MiningIntelligence;
import com.sbvision.learning.LearningEngine;
import com.sbvision.ui.Fx;
import com.sbvision.ui.Page;
import com.sbvision.ui.UiSnapshot;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Intelligence dashboard: mining, fishing, farming stats and learning engine data. */
public final class IntelligencePage implements Page {
    private static final DateTimeFormatter T = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final AppContext ctx;
    private final VBox root = new VBox(12);

    // Mining section
    private final Label miningRecommendation = Fx.label("--", null);
    private final Label miningCoins = Fx.label("--", null);
    private final Label miningXp = Fx.label("--", null);
    private final Label miningCollected = Fx.label("--", null);
    private final Label miningSession = Fx.label("--", null);

    // Fishing section
    private final Label fishingRecommendation = Fx.label("--", null);
    private final Label fishingCoins = Fx.label("--", null);
    private final Label fishingXp = Fx.label("--", null);
    private final Label fishingCollected = Fx.label("--", null);
    private final Label fishingSession = Fx.label("--", null);

    // Farming section
    private final Label farmingRecommendation = Fx.label("--", null);
    private final Label farmingCoins = Fx.label("--", null);
    private final Label farmingXp = Fx.label("--", null);
    private final Label farmingCollected = Fx.label("--", null);
    private final Label farmingSession = Fx.label("--", null);

    // Learning section
    private final Label totalSamples = Fx.label("0", null);
    private final ListView<String> recentEvents = new ListView<>();
    private final ListView<String> confidenceList = new ListView<>();

    private final Timeline refreshTimer;

    public IntelligencePage(AppContext ctx) {
        this.ctx = ctx;

        // --- Mining card ---
        miningRecommendation.setWrapText(true);
        miningRecommendation.setMaxWidth(500);
        GridPane miningGrid = new GridPane();
        miningGrid.setHgap(16);
        miningGrid.setVgap(6);
        Fx.row(miningGrid, 0, "Recommendation", miningRecommendation);
        Fx.row(miningGrid, 1, "Coins/hr", miningCoins);
        Fx.row(miningGrid, 2, "XP/hr", miningXp);
        Fx.row(miningGrid, 3, "Total collected", miningCollected);
        Fx.row(miningGrid, 4, "Session time", miningSession);
        VBox miningCard = Fx.card("Mining Intelligence", miningGrid);

        // --- Fishing card ---
        fishingRecommendation.setWrapText(true);
        fishingRecommendation.setMaxWidth(500);
        GridPane fishingGrid = new GridPane();
        fishingGrid.setHgap(16);
        fishingGrid.setVgap(6);
        Fx.row(fishingGrid, 0, "Recommendation", fishingRecommendation);
        Fx.row(fishingGrid, 1, "Coins/hr", fishingCoins);
        Fx.row(fishingGrid, 2, "XP/hr", fishingXp);
        Fx.row(fishingGrid, 3, "Total collected", fishingCollected);
        Fx.row(fishingGrid, 4, "Session time", fishingSession);
        VBox fishingCard = Fx.card("Fishing Intelligence", fishingGrid);

        // --- Farming card ---
        farmingRecommendation.setWrapText(true);
        farmingRecommendation.setMaxWidth(500);
        GridPane farmingGrid = new GridPane();
        farmingGrid.setHgap(16);
        farmingGrid.setVgap(6);
        Fx.row(farmingGrid, 0, "Recommendation", farmingRecommendation);
        Fx.row(farmingGrid, 1, "Coins/hr", farmingCoins);
        Fx.row(farmingGrid, 2, "XP/hr", farmingXp);
        Fx.row(farmingGrid, 3, "Total collected", farmingCollected);
        Fx.row(farmingGrid, 4, "Session time", farmingSession);
        VBox farmingCard = Fx.card("Farming Intelligence", farmingGrid);

        // --- Learning card ---
        GridPane learningSummary = new GridPane();
        learningSummary.setHgap(16);
        learningSummary.setVgap(6);
        Fx.row(learningSummary, 0, "Total learning samples", totalSamples);

        recentEvents.setPrefHeight(160);
        confidenceList.setPrefHeight(140);

        VBox learningCard = Fx.card("Learning Engine", learningSummary,
                Fx.label("Recent Learning Events", "muted"), recentEvents,
                Fx.label("Confidence Adjustments", "muted"), confidenceList);
        VBox.setVgrow(learningCard, Priority.ALWAYS);

        // --- Layout ---
        HBox topRow = new HBox(12, miningCard, fishingCard, farmingCard);
        HBox.setHgrow(miningCard, Priority.ALWAYS);
        HBox.setHgrow(fishingCard, Priority.ALWAYS);
        HBox.setHgrow(farmingCard, Priority.ALWAYS);

        root.getChildren().addAll(topRow, learningCard);
        root.setPadding(new Insets(4));

        // Auto-refresh every 2 seconds
        refreshTimer = new Timeline(new KeyFrame(Duration.seconds(2), e -> refreshIntelligence()));
        refreshTimer.setCycleCount(Timeline.INDEFINITE);
    }

    @Override public String title() { return "Intelligence"; }
    @Override public Node view() { return root; }

    @Override
    public void onShow() {
        refreshTimer.play();
        refreshIntelligence();
    }

    @Override
    public void refresh(UiSnapshot s) {
        // Uses its own timer for intelligence-specific refresh.
    }

    private void refreshIntelligence() {
        try {
            refreshMining();
            refreshFishing();
            refreshFarming();
            refreshLearning();
        } catch (RuntimeException e) {
            // Silently handle refresh errors
        }
    }

    private void refreshMining() {
        MiningIntelligence mi = ctx.miningIntelligence();
        if (mi == null) return;

        miningRecommendation.setText(mi.recommend());
        miningCoins.setText(String.format(Locale.ROOT, "%,.0f", mi.coinsPerHour()));
        miningXp.setText(String.format(Locale.ROOT, "%,.0f", mi.xpPerHour()));

        Map<String, Object> stats = mi.getStats();
        @SuppressWarnings("unchecked")
        Map<String, Long> resources = (Map<String, Long>) stats.getOrDefault("resourcesCollected", Map.of());
        long totalItems = resources.values().stream().mapToLong(Long::longValue).sum();
        miningCollected.setText(String.format(Locale.ROOT, "%,d items", totalItems));

        Object duration = stats.get("sessionDurationMinutes");
        miningSession.setText(duration != null ? Fx.duration(((Number) duration).longValue() * 60_000) : "--");
    }

    private void refreshFishing() {
        FishingIntelligence fi = ctx.fishingIntelligence();
        if (fi == null) return;

        fishingRecommendation.setText(fi.recommend());
        fishingCoins.setText(String.format(Locale.ROOT, "%,.0f", fi.coinsPerHour()));
        fishingXp.setText(String.format(Locale.ROOT, "%,.0f", fi.xpPerHour()));

        Map<String, Object> stats = fi.getStats();
        @SuppressWarnings("unchecked")
        Map<String, Long> catches = (Map<String, Long>) stats.getOrDefault("catches", Map.of());
        long totalItems = catches.values().stream().mapToLong(Long::longValue).sum();
        fishingCollected.setText(String.format(Locale.ROOT, "%,d items", totalItems));

        Object duration = stats.get("sessionDurationMinutes");
        fishingSession.setText(duration != null ? Fx.duration(((Number) duration).longValue() * 60_000) : "--");
    }

    private void refreshFarming() {
        FarmingIntelligence fi = ctx.farmingIntelligence();
        if (fi == null) return;

        farmingRecommendation.setText(fi.recommend());
        farmingCoins.setText(String.format(Locale.ROOT, "%,.0f", fi.coinsPerHour()));
        farmingXp.setText(String.format(Locale.ROOT, "%,.0f", fi.xpPerHour()));

        Map<String, Object> stats = fi.getStats();
        @SuppressWarnings("unchecked")
        Map<String, Long> crops = (Map<String, Long>) stats.getOrDefault("cropsHarvested", Map.of());
        long totalItems = crops.values().stream().mapToLong(Long::longValue).sum();
        farmingCollected.setText(String.format(Locale.ROOT, "%,d items", totalItems));

        Object duration = stats.get("sessionDurationMinutes");
        farmingSession.setText(duration != null ? Fx.duration(((Number) duration).longValue() * 60_000) : "--");
    }

    private void refreshLearning() {
        LearningEngine le = ctx.learningEngine();
        if (le == null) return;

        totalSamples.setText(String.valueOf(le.totalSamples()));

        // Recent events
        List<LearningEngine.LearningEvent> events = le.recentEvents(5);
        recentEvents.getItems().setAll(
                events.stream().map(this::formatEvent).toList()
        );

        // Confidence adjustments
        Map<String, Double> adjustments = le.allConfidenceAdjustments();
        confidenceList.getItems().setAll(
                adjustments.entrySet().stream()
                        .map(e -> String.format(Locale.ROOT, "%s: %.2fx", e.getKey(), e.getValue()))
                        .toList()
        );
    }

    private String formatEvent(LearningEngine.LearningEvent e) {
        String time = LocalTime.ofInstant(e.timestamp(), ZoneId.systemDefault()).format(T);
        return String.format(Locale.ROOT, "%s  %s  predicted: %,.0f  actual: %,.0f  (%.0f%%)  %s",
                time, e.strategyName(), e.predicted(), e.actual(), e.accuracy() * 100, e.assessment());
    }
}
