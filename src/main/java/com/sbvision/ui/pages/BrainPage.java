package com.sbvision.ui.pages;

import com.sbvision.AppContext;
import com.sbvision.brain.AiBrain;
import com.sbvision.strategy.Strategy;
import com.sbvision.strategy.Objective;
import com.sbvision.memory.Decision;
import com.sbvision.ui.Fx;
import com.sbvision.ui.Page;
import com.sbvision.ui.UiSnapshot;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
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

/** AI Brain monitoring and control page. */
public final class BrainPage implements Page {
    private static final DateTimeFormatter T = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final AppContext ctx;
    private final VBox root = new VBox(12);

    // State indicators
    private final Label stateLabel = Fx.label("IDLE", "activity-big");
    private final Label stateIndicator = new Label("●");
    private final Label phaseLabel = Fx.label("--", null);

    // Strategy info
    private final Label objectiveLabel = Fx.label("--", null);
    private final Label strategyName = Fx.label("--", null);
    private final Label strategyReasoning = Fx.label("--", "muted");
    private final ProgressBar confidenceBar = new ProgressBar(0);
    private final Label confidenceText = Fx.label("0%", null);
    private final Label coinsPerHour = Fx.label("--", null);

    // Decisions list
    private final ListView<String> decisions = new ListView<>();

    // Controls
    private final Button startBtn = new Button("Start");
    private final Button pauseBtn = new Button("Pause");
    private final Button stopBtn = new Button("Stop");
    private final ComboBox<Objective> objectiveSelector = new ComboBox<>();

    private final Timeline refreshTimer;

    public BrainPage(AppContext ctx) {
        this.ctx = ctx;

        // --- State card ---
        stateIndicator.setStyle("-fx-text-fill: gray; -fx-font-size: 18px;");
        HBox stateRow = new HBox(8, stateIndicator, stateLabel);
        stateRow.setAlignment(Pos.CENTER_LEFT);

        GridPane stateGrid = new GridPane();
        stateGrid.setHgap(16);
        stateGrid.setVgap(6);
        Fx.row(stateGrid, 0, "Phase", phaseLabel);
        Fx.row(stateGrid, 1, "Current objective", objectiveLabel);

        VBox stateCard = Fx.card("AI Brain State", stateRow, stateGrid);

        // --- Strategy card ---
        confidenceBar.setPrefWidth(200);
        HBox confRow = new HBox(8, confidenceBar, confidenceText);
        confRow.setAlignment(Pos.CENTER_LEFT);

        strategyReasoning.setWrapText(true);
        strategyReasoning.setMaxWidth(400);

        GridPane stratGrid = new GridPane();
        stratGrid.setHgap(16);
        stratGrid.setVgap(6);
        Fx.row(stratGrid, 0, "Active strategy", strategyName);
        Fx.row(stratGrid, 1, "Reasoning", strategyReasoning);
        Fx.row(stratGrid, 2, "Confidence", confRow);
        Fx.row(stratGrid, 3, "Est. coins/hr", coinsPerHour);

        VBox strategyCard = Fx.card("Active Strategy", stratGrid);

        // --- Controls card ---
        startBtn.getStyleClass().add("primary");
        startBtn.setOnAction(e -> ctx.aiBrain().start());
        pauseBtn.setOnAction(e -> ctx.aiBrain().pause());
        stopBtn.setOnAction(e -> ctx.aiBrain().stop());

        objectiveSelector.setItems(FXCollections.observableArrayList(Objective.values()));
        objectiveSelector.setButtonCell(new ObjectiveCell());
        objectiveSelector.setCellFactory(lv -> new ObjectiveCell());
        objectiveSelector.setPrefWidth(260);
        objectiveSelector.setOnAction(e -> {
            var selected = objectiveSelector.getValue();
            if (selected != null) ctx.aiBrain().setObjective(selected);
        });

        HBox buttons = new HBox(8, startBtn, pauseBtn, stopBtn);
        buttons.setAlignment(Pos.CENTER_LEFT);
        HBox controlRow = new HBox(16, buttons, Fx.label("Objective:", "muted"), objectiveSelector);
        controlRow.setAlignment(Pos.CENTER_LEFT);

        VBox controlsCard = Fx.card("Controls", controlRow);

        // --- Decisions card ---
        decisions.setPrefHeight(280);

        VBox decisionsCard = Fx.card("Recent Decisions", decisions);
        VBox.setVgrow(decisionsCard, Priority.ALWAYS);

        // --- Layout ---
        HBox top = new HBox(12, stateCard, strategyCard);
        HBox.setHgrow(stateCard, Priority.ALWAYS);
        HBox.setHgrow(strategyCard, Priority.ALWAYS);
        root.getChildren().addAll(top, controlsCard, decisionsCard);
        root.setPadding(new Insets(4));

        // Refresh timer: poll AI brain state every second
        refreshTimer = new Timeline(new KeyFrame(Duration.seconds(1), e -> refreshBrain()));
        refreshTimer.setCycleCount(Timeline.INDEFINITE);
    }

    @Override public String title() { return "AI Brain"; }
    @Override public Node view() { return root; }

    @Override
    public void onShow() {
        refreshTimer.play();
        refreshBrain();
    }

    @Override
    public void refresh(UiSnapshot s) {
        // The page uses its own timer for brain-specific refresh; nothing needed from UiSnapshot.
    }

    private void refreshBrain() {
        try {
            AiBrain brain = ctx.aiBrain();
            if (brain == null) return;

            // State
            var state = brain.state();
            stateLabel.setText(state != null ? state.name() : "UNKNOWN");
            stateLabel.getStyleClass().removeIf(c -> c.startsWith("act-"));
            updateStateIndicator(state);

            // Phase
            var phase = brain.phase();
            phaseLabel.setText(phase != null ? phase.name() : "--");

            // Objective
            var obj = brain.objective();
            objectiveLabel.setText(obj != null ? obj.description() : "--");
            if (obj != null && objectiveSelector.getValue() != obj) {
                objectiveSelector.setValue(obj);
            }

            // Strategy
            Strategy strat = brain.activeStrategy();
            if (strat != null) {
                strategyName.setText(strat.name());
                strategyReasoning.setText(strat.reasoning() != null ? strat.reasoning() : "--");
                confidenceBar.setProgress(strat.confidence());
                confidenceText.setText(Fx.pct(strat.confidence()));
                coinsPerHour.setText(String.format(Locale.ROOT, "%,.0f", strat.estimatedCoinsPerHour()));
            } else {
                strategyName.setText("--");
                strategyReasoning.setText("--");
                confidenceBar.setProgress(0);
                confidenceText.setText("0%");
                coinsPerHour.setText("--");
            }

            // Overall confidence from brain
            double brainConf = brain.confidence();
            if (strat == null) {
                confidenceBar.setProgress(brainConf);
                confidenceText.setText(Fx.pct(brainConf));
            }

            // Recent decisions
            List<Decision> recent = brain.recentDecisions();
            if (recent != null && !recent.isEmpty()) {
                decisions.getItems().setAll(
                        recent.stream().limit(10).map(this::formatDecision).toList()
                );
            }

            // Button states
            boolean running = state != null && state.name().equals("RUNNING");
            boolean paused = state != null && state.name().equals("PAUSED");
            startBtn.setDisable(running);
            pauseBtn.setDisable(!running);
            stopBtn.setDisable(!running && !paused);
        } catch (RuntimeException e) {
            // Silently handle refresh errors to avoid flooding logs
        }
    }

    private void updateStateIndicator(Enum<?> state) {
        if (state == null) {
            stateIndicator.setStyle("-fx-text-fill: gray; -fx-font-size: 18px;");
            return;
        }
        String color = switch (state.name()) {
            case "RUNNING" -> "#2ecc71";
            case "PAUSED" -> "#f1c40f";
            case "ERROR" -> "#e74c3c";
            default -> "#95a5a6";
        };
        stateIndicator.setStyle("-fx-text-fill: " + color + "; -fx-font-size: 18px;");
    }

    private String formatDecision(Decision d) {
        String time = LocalTime.ofInstant(d.timestamp(), ZoneId.systemDefault()).format(T);
        String prefix = d.wasSwitch() ? "[SWITCH] " : "";
        return String.format(Locale.ROOT, "%s  %s%s  %s  (%.0f%% conf, ~%,.0f c/hr)",
                time, prefix, d.strategyName(), d.reason(), d.confidence() * 100, d.estimatedCoinsPerHour());
    }

    /** Cell renderer that shows the objective name and its description. */
    private static class ObjectiveCell extends ListCell<Objective> {
        @Override
        protected void updateItem(Objective item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setText(null);
            } else {
                setText(item.name() + " - " + item.description());
            }
        }
    }
}
