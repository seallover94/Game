package com.sbvision.ui.pages;

import com.sbvision.AppContext;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.recognition.RecognizedObject;
import com.sbvision.ui.Fx;
import com.sbvision.ui.Page;
import com.sbvision.ui.UiSnapshot;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** Live preview, current activity, confidence, objects, performance, model status and history. */
public final class DashboardPage implements Page {
    private static final DateTimeFormatter T = DateTimeFormatter.ofPattern("HH:mm:ss");
    private final AppContext ctx;
    private final VBox root = new VBox(12);
    private final ImageView preview = new ImageView();
    private WritableImage fxImage;
    private final Label activity = Fx.label("UNKNOWN", "activity-big");
    private final Label reason = Fx.label("", "muted");
    private final ProgressBar confidence = new ProgressBar(0);
    private final Label confText = Fx.label("0%", null);
    private final Map<Activity, ProgressBar> scoreBars = new EnumMap<>(Activity.class);
    private final Map<Activity, Label> scoreLabels = new EnumMap<>(Activity.class);
    private final ListView<String> objects = new ListView<>();
    private final ListView<String> history = new ListView<>();
    private final Label fps = new Label(), latency = new Label(), cpu = new Label(), ram = new Label(),
            frames = new Label(), model = new Label(), capture = new Label();
    private Activity lastActivity;

    public DashboardPage(AppContext ctx) {
        this.ctx = ctx;
        preview.setPreserveRatio(true);
        preview.setFitWidth(640);
        VBox previewCard = Fx.card("Live preview", preview);

        confidence.setPrefWidth(260);
        VBox scores = new VBox(4);
        for (Activity a : Activity.RECOGNISED) {
            if (!com.sbvision.AppContext.isEnabled(ctx.config(), a)) continue;
            ProgressBar b = new ProgressBar(0);
            b.setPrefWidth(200);
            b.getStyleClass().add("bar-" + a.name().toLowerCase(Locale.ROOT));
            Label l = new Label("0.00");
            scoreBars.put(a, b);
            scoreLabels.put(a, l);
            HBox row = new HBox(8, Fx.label(String.format("%-8s", a), "mono"), b, l);
            scores.getChildren().add(row);
        }
        VBox state = Fx.card("Detected activity", activity, new HBox(8, confidence, confText), reason,
                Fx.label("Per-frame scores", "muted"), scores);

        GridPane perf = new GridPane();
        perf.setHgap(16);
        perf.setVgap(4);
        Fx.row(perf, 0, "Processing FPS", fps);
        Fx.row(perf, 1, "Latency avg / p95", latency);
        Fx.row(perf, 2, "Process CPU", cpu);
        Fx.row(perf, 3, "Heap memory", ram);
        Fx.row(perf, 4, "Frames captured / dropped", frames);
        Fx.row(perf, 5, "Capture", capture);
        Fx.row(perf, 6, "Model", model);
        model.setWrapText(true);
        model.setMaxWidth(380);

        objects.setPrefHeight(220);
        history.setPrefHeight(220);
        VBox right = new VBox(12, state, Fx.card("Performance", perf));
        HBox top = new HBox(12, previewCard, right);
        HBox bottom = new HBox(12, Fx.card("Recognised objects", objects), Fx.card("Recognition history", history));
        HBox.setHgrow(bottom.getChildren().get(0), Priority.ALWAYS);
        HBox.setHgrow(bottom.getChildren().get(1), Priority.ALWAYS);
        root.getChildren().addAll(top, bottom);
    }

    @Override public String title() { return "Dashboard"; }
    @Override public Node view() { return root; }

    @Override
    public void refresh(UiSnapshot s) {
        var p = s.perf();
        fps.setText(Fx.f1(p.fps()));
        latency.setText(Fx.f1(p.avgMillis()) + " / " + Fx.f1(p.p95Millis()) + " ms  (errors " + p.errors() + ")");
        cpu.setText(s.usage().processCpuPercent() < 0 ? "n/a" : Fx.f1(s.usage().processCpuPercent()) + " %");
        ram.setText(s.usage().heapUsedMb() + " / " + s.usage().heapMaxMb() + " MB");
        frames.setText(s.captured() + " / " + s.dropped() + "  (queue " + s.queueSize() + ")");
        capture.setText(s.captureStatus());
        model.setText(s.model().state() + ": " + s.model().message());

        RecognitionResult r = s.result();
        if (r == null || !s.newResult()) return;
        if (r.preview() != null) {
            fxImage = SwingFXUtils.toFXImage(r.preview(), fxImage != null && fxImage.getWidth() == r.preview().getWidth()
                    && fxImage.getHeight() == r.preview().getHeight() ? fxImage : null);
            preview.setImage(fxImage);
        }
        activity.setText(r.state().activity().name());
        activity.getStyleClass().removeIf(c -> c.startsWith("act-"));
        activity.getStyleClass().add("act-" + r.state().activity().name().toLowerCase(Locale.ROOT));
        confidence.setProgress(r.state().confidence());
        confText.setText(Fx.pct(r.state().confidence()) + (r.state().ambiguous() ? " (ambiguous)" : ""));
        reason.setText(r.state().reason());
        for (Activity a : scoreBars.keySet()) {
            scoreBars.get(a).setProgress(r.frameScore(a));
            scoreLabels.get(a).setText(Fx.f2(r.frameScore(a)));
        }
        objects.getItems().setAll(r.objects().stream().limit(60).map(DashboardPage::describe).toList());
        if (r.state().activity() != lastActivity) {
            lastActivity = r.state().activity();
            history.getItems().add(0, LocalTime.ofInstant(r.timestamp(), ZoneId.systemDefault()).format(T) + "  "
                    + r.state().activity() + "  " + Fx.pct(r.state().confidence()));
        }
        r.events().forEach(e -> history.getItems().add(0, LocalTime.ofInstant(e.timestamp(), ZoneId.systemDefault()).format(T)
                + "    • " + e.type() + " (" + Fx.f2(e.confidence()) + ")"));
        if (history.getItems().size() > 300) history.getItems().remove(300, history.getItems().size());
    }

    private static String describe(RecognizedObject o) {
        return String.format(Locale.ROOT, "%-22s %.2f  [%s] @ %.0f,%.0f %.0fx%.0f", o.label(), o.confidence(),
                o.source().name().charAt(0), o.box().x(), o.box().y(), o.box().width(), o.box().height());
    }
}
