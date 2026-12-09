package com.sbvision.ui.pages;

import com.sbvision.AppContext;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.ActivityEvidence;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.recognition.VisionEvent;
import com.sbvision.ui.Fx;
import com.sbvision.ui.Page;
import com.sbvision.ui.UiSnapshot;
import javafx.scene.Node;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Detail page for one activity: score timeline, feature breakdown, objects and events. */
public final class ActivityPage implements Page {
    private static final int POINTS = 150;
    private static final DateTimeFormatter T = DateTimeFormatter.ofPattern("HH:mm:ss");
    private final Activity activity;
    private final String description;
    private final VBox root = new VBox(12);
    private final XYChart.Series<Number, Number> frameSeries = new XYChart.Series<>();
    private final XYChart.Series<Number, Number> smoothSeries = new XYChart.Series<>();
    private final NumberAxis xAxis = new NumberAxis();
    private final ListView<String> features = new ListView<>();
    private final ListView<String> objects = new ListView<>();
    private final ListView<String> events = new ListView<>();
    private final Label counts = Fx.label("", "muted");
    private final Map<String, Integer> eventCounts = new TreeMap<>();
    private long x;

    public ActivityPage(AppContext ctx, Activity activity, String description) {
        this.activity = activity;
        this.description = description;
        xAxis.setAutoRanging(false);
        xAxis.setForceZeroInRange(false);
        xAxis.setLabel("frame");
        NumberAxis y = new NumberAxis(0, 1, 0.25);
        LineChart<Number, Number> chart = new LineChart<>(xAxis, y);
        chart.setAnimated(false);
        chart.setCreateSymbols(false);
        chart.setPrefHeight(260);
        frameSeries.setName("per-frame score");
        smoothSeries.setName("smoothed score");
        chart.getData().add(frameSeries);
        chart.getData().add(smoothSeries);
        features.setPrefHeight(230);
        objects.setPrefHeight(230);
        events.setPrefHeight(230);
        Label desc = Fx.label(description, "muted");
        desc.setWrapText(true);
        HBox lists = new HBox(12, Fx.card("Feature breakdown", features), Fx.card("Objects", objects),
                Fx.card("Events", counts, events));
        lists.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        root.getChildren().addAll(Fx.card(activity + " recognition", desc, chart), lists);
    }

    @Override public String title() { return activity.name().charAt(0) + activity.name().substring(1).toLowerCase(Locale.ROOT); }
    @Override public Node view() { return root; }

    @Override
    public void refresh(UiSnapshot s) {
        RecognitionResult r = s.result();
        if (r == null || !s.newResult()) return;
        ActivityEvidence ev = r.evidence().get(activity);
        if (ev == null) return;
        x++;
        add(frameSeries, ev.score());
        add(smoothSeries, r.state().smoothedScores().getOrDefault(activity, 0.0));
        xAxis.setLowerBound(Math.max(0, x - POINTS));
        xAxis.setUpperBound(Math.max(POINTS, x));
        features.getItems().setAll(ev.features().entrySet().stream()
                .map(e -> String.format(Locale.ROOT, "%-18s %.3f", e.getKey(), e.getValue())).toList());
        objects.getItems().setAll(ev.objects().stream().map(o -> String.format(Locale.ROOT, "%-20s %.2f [%s]",
                o.label(), o.confidence(), o.source())).toList());
        for (VisionEvent e : ev.events()) {
            eventCounts.merge(e.type(), 1, Integer::sum);
            events.getItems().add(0, LocalTime.ofInstant(e.timestamp(), ZoneId.systemDefault()).format(T) + " "
                    + e.type() + " " + Fx.f2(e.confidence()) + " " + (e.detail() == null ? "" : e.detail()));
        }
        if (events.getItems().size() > 200) events.getItems().remove(200, events.getItems().size());
        counts.setText("Session totals: " + eventCounts);
    }

    private void add(XYChart.Series<Number, Number> s, double v) {
        s.getData().add(new XYChart.Data<>(x, v));
        if (s.getData().size() > POINTS) s.getData().remove(0);
    }

    public String description() { return description; }
}
