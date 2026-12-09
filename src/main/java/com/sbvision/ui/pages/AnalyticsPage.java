package com.sbvision.ui.pages;

import com.sbvision.AppContext;
import com.sbvision.analytics.ActivityStatistics;
import com.sbvision.database.ModelRepository;
import com.sbvision.ui.Fx;
import com.sbvision.ui.Page;
import com.sbvision.ui.UiSnapshot;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;

/** Activity statistics for this run and all-time (from SQLite), sessions and model evaluations. */
public final class AnalyticsPage implements Page {
    private static final DateTimeFormatter T = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss");
    private final AppContext ctx;
    private final Executor background;
    private final VBox root = new VBox(12);
    private final PieChart runPie = new PieChart(), allPie = new PieChart();
    private final BarChart<String, Number> events = new BarChart<>(new CategoryAxis(), new NumberAxis());
    private final ListView<String> sessions = new ListView<>();
    private final ListView<String> evaluations = new ListView<>();
    private long lastRefresh;

    public AnalyticsPage(AppContext ctx, Executor background) {
        this.ctx = ctx;
        this.background = background;
        runPie.setTitle("This run");
        allPie.setTitle("All time (stored sessions)");
        for (PieChart p : List.of(runPie, allPie)) { p.setAnimated(false); p.setPrefSize(320, 260); }
        events.setAnimated(false);
        events.setLegendVisible(false);
        events.setPrefHeight(260);
        events.setTitle("Events (all time)");
        Button refresh = new Button("Refresh from database");
        refresh.setOnAction(e -> loadFromDb());
        HBox charts = new HBox(12, Fx.card("Time per activity", new HBox(8, runPie, allPie)), Fx.card("Events", events));
        HBox.setHgrow(charts.getChildren().get(1), Priority.ALWAYS);
        sessions.setPrefHeight(220);
        evaluations.setPrefHeight(220);
        HBox lists = new HBox(12, Fx.card("Recent activity sessions", sessions), Fx.card("Model evaluations", evaluations));
        lists.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        root.getChildren().addAll(refresh, charts, lists);
    }

    @Override public String title() { return "Analytics"; }
    @Override public Node view() { return root; }
    @Override public void onShow() { loadFromDb(); }

    @Override
    public void refresh(UiSnapshot s) {
        long now = System.currentTimeMillis();
        if (now - lastRefresh < 2000) return;
        lastRefresh = now;
        ActivityStatistics st = ctx.statistics();
        setPie(runPie, st.millisPerActivity().entrySet().stream()
                .map(e -> Map.entry(e.getKey().name(), e.getValue())).toList());
        sessions.getItems().setAll(st.recentSessions().stream().map(x -> String.format(Locale.ROOT, "%s  %-8s %s  conf %.2f  (%d frames)",
                LocalDateTime.ofInstant(x.start(), ZoneId.systemDefault()).format(T), x.activity(),
                Fx.duration(x.duration().toMillis()), x.avgConfidence(), x.frames())).toList());
    }

    private void loadFromDb() {
        background.execute(() -> {
            try {
                var totals = ctx.recognitionRepository().totalMillisPerActivity();
                var counts = ctx.recognitionRepository().eventCounts();
                List<ModelRepository.EvaluationRow> evals = ctx.modelRepository().evaluations(50);
                Platform.runLater(() -> {
                    setPie(allPie, totals.entrySet().stream().toList());
                    XYChart.Series<String, Number> series = new XYChart.Series<>();
                    counts.forEach((k, v) -> series.getData().add(new XYChart.Data<>(k, v)));
                    events.getData().setAll(List.of(series));
                    evaluations.getItems().setAll(evals.stream().map(e -> e.kind().equals("activity")
                            ? String.format(Locale.ROOT, "#%d %s activity  accuracy %.3f  correct %d  misclassified %d",
                                e.id(), LocalDateTime.ofInstant(e.createdAt(), ZoneId.systemDefault()).format(T), e.accuracy(), e.tp(), e.fn())
                            : String.format(Locale.ROOT, "#%d %s detection  P %.3f R %.3f mAP50 %.3f  TP %d FP %d FN %d",
                                e.id(), LocalDateTime.ofInstant(e.createdAt(), ZoneId.systemDefault()).format(T),
                                e.precision(), e.recall(), e.map50(), e.tp(), e.fp(), e.fn())).toList());
                });
            } catch (RuntimeException ex) {
                Platform.runLater(() -> evaluations.getItems().setAll("Database error: " + ex.getMessage()));
            }
        });
    }

    private static void setPie(PieChart pie, List<Map.Entry<String, Long>> data) {
        pie.getData().setAll(data.stream().filter(e -> e.getValue() > 0)
                .map(e -> new PieChart.Data(e.getKey() + " " + Fx.duration(e.getValue()), e.getValue())).toList());
    }
}
