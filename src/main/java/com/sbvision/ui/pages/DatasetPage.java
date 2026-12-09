package com.sbvision.ui.pages;

import com.sbvision.AppContext;
import com.sbvision.models.ModelStatus;
import com.sbvision.models.dataset.DatasetManager;
import com.sbvision.models.eval.ActivityEvaluator;
import com.sbvision.recognition.Activity;
import com.sbvision.ui.Fx;
import com.sbvision.ui.Page;
import com.sbvision.ui.UiSnapshot;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import org.opencv.core.Mat;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/** Dataset collection/labelling, YOLO export, evaluation and model version management. */
public final class DatasetPage implements Page {
    private final AppContext ctx;
    private final Executor background;
    private final VBox root = new VBox(12);
    private final ComboBox<Activity> label = new ComboBox<>();
    private final TextArea log = new TextArea();
    private final ListView<String> counts = new ListView<>();
    private final ListView<String> models = new ListView<>();

    public DatasetPage(AppContext ctx, Executor background) {
        this.ctx = ctx;
        this.background = background;
        label.getItems().addAll(Activity.values());
        label.setValue(Activity.MINING);

        Button capture = new Button("Capture current frame");
        capture.setOnAction(e -> run("Capture", () -> {
            Mat m = ctx.engine().requestSnapshot().get(3, TimeUnit.SECONDS);
            try {
                long id = ctx.dataset().addFrame(m, label.getValue(), "live");
                return "Saved frame as dataset image #" + id + " labelled " + label.getValue();
            } finally {
                m.release();
            }
        }));
        Button importBtn = new Button("Import folder…");
        importBtn.setOnAction(e -> {
            File dir = new DirectoryChooser().showDialog(root.getScene().getWindow());
            if (dir != null) run("Import", () -> "Imported " + ctx.dataset().importFolder(dir.toPath(), null) + " images from " + dir);
        });
        Button resplit = new Button("Stratified re-split");
        resplit.setOnAction(e -> run("Re-split", () -> "Validation images per label: " + ctx.dataset().resplitStratified(42)));
        Button export = new Button("Export YOLO dataset…");
        export.setOnAction(e -> {
            File dir = new DirectoryChooser().showDialog(root.getScene().getWindow());
            if (dir != null) run("Export", () -> "Exported classes " + ctx.dataset().exportYolo(dir.toPath()) + " to " + dir
                    + "\nTrain with: yolo detect train data=" + new File(dir, "data.yaml") + " model=yolov8n.pt imgsz=640"
                    + "\nThen: yolo export model=runs/detect/train/weights/best.pt format=onnx, copy the .onnx into models/");
        });
        Button evaluate = new Button("Evaluate on validation split");
        evaluate.setOnAction(e -> run("Evaluate", () -> {
            boolean wasRunning = ctx.isRunning();
            if (wasRunning) return "Stop live capture before evaluating (the engine is shared).";
            ctx.engine().setPreviewEnabled(false);
            try {
                StringBuilder sb = new StringBuilder(ActivityEvaluator.format(
                        ctx.evaluation().evaluateActivities(ctx.engine(), DatasetManager.VAL, null)));
                if (ctx.modelManager().detector().isReady()) {
                    var d = ctx.evaluation().evaluateDetector(ctx.modelManager().detector(), DatasetManager.VAL,
                            ctx.modelRepository().active().map(v -> v.id()).orElse(null));
                    sb.append(String.format(Locale.ROOT, "%nDetector: P=%.3f R=%.3f F1=%.3f mAP50=%.3f TP=%d FP=%d FN=%d",
                            d.precision(), d.recall(), d.f1(), d.map50(), d.tp(), d.fp(), d.fn()));
                } else {
                    sb.append("\nDetector evaluation skipped: no model loaded.");
                }
                return sb.toString();
            } finally {
                ctx.engine().setPreviewEnabled(ctx.config().processing.previewEnabled);
            }
        }));
        Button reload = new Button("Rescan & reload models");
        reload.setOnAction(e -> run("Models", () -> {
            ModelStatus s = ctx.loadModel();
            return "Model " + s.state() + ": " + s.message();
        }));

        log.setEditable(false);
        log.setPrefRowCount(14);
        log.getStyleClass().add("mono");
        counts.setPrefHeight(180);
        models.setPrefHeight(180);
        HBox actions = new HBox(8, Fx.label("Label:", null), label, capture, importBtn, resplit, export, evaluate, reload);
        HBox lists = new HBox(12, Fx.card("Images per split / label", counts), Fx.card("Model versions", models));
        lists.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        root.getChildren().addAll(Fx.card("Dataset & training", actions,
                Fx.label("Labelled data is the only way accuracy improves: capture frames, label them, annotate boxes "
                        + "(or import YOLO labels), export, train, drop the ONNX model in models/, evaluate.", "muted")),
                lists, Fx.card("Output", log));
    }

    private void run(String what, Callable<String> task) {
        log.appendText("[" + what + "] running…\n");
        background.execute(() -> {
            String msg;
            try {
                msg = task.call();
            } catch (Exception ex) {
                msg = "failed: " + (ex.getMessage() == null ? ex.toString() : ex.getMessage());
            }
            String m = msg;
            Platform.runLater(() -> {
                log.appendText("[" + what + "] " + m + "\n");
                onShow();
            });
        });
    }

    @Override public String title() { return "Dataset"; }
    @Override public Node view() { return root; }

    @Override
    public void onShow() {
        background.execute(() -> {
            try {
                var c = ctx.dataset().repository().counts();
                int ann = ctx.dataset().repository().annotationCount();
                var v = ctx.modelRepository().versions();
                Platform.runLater(() -> {
                    counts.getItems().setAll(c.entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).toList());
                    counts.getItems().add("annotations: " + ann);
                    models.getItems().setAll(v.stream().map(m -> (m.active() ? "● " : "  ") + m.fileName() + "  v" + m.version()
                            + "  " + m.sha256().substring(0, 10) + "  " + m.sizeBytes() / 1024 + " KB").toList());
                    if (v.isEmpty()) models.getItems().add("No models registered. Put a YOLO .onnx in '" + ctx.config().model.modelsDir + "'.");
                });
            } catch (RuntimeException e) {
                Platform.runLater(() -> log.appendText("Database error: " + e.getMessage() + "\n"));
            }
        });
    }

    @Override public void refresh(UiSnapshot s) {}
}
