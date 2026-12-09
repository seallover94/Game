package com.sbvision.ui.pages;

import com.sbvision.AppContext;
import com.sbvision.config.AppConfig;
import com.sbvision.ui.Fx;
import com.sbvision.ui.Page;
import com.sbvision.ui.UiSnapshot;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Edits config.json. Classifier thresholds apply live; capture/processing settings on next start or restart. */
public final class SettingsPage implements Page {
    private record Binding(TextField field, Supplier<String> get, Consumer<String> set) {}

    private final AppContext ctx;
    private final VBox root = new VBox(12);
    private final List<Binding> bindings = new ArrayList<>();
    private final Label status = Fx.label("", "muted");
    private final CheckBox preview = new CheckBox("Live preview (costs some CPU)");

    public SettingsPage(AppContext ctx) {
        this.ctx = ctx;
        AppConfig c = ctx.config();
        GridPane capture = grid();
        int r = 0;
        bind(capture, r++, "Source (screen | screen:x,y,w,h | folder:dir | video:file)", () -> c.capture.source, v -> c.capture.source = v);
        bind(capture, r++, "Target FPS", () -> "" + c.capture.targetFps, v -> c.capture.targetFps = Double.parseDouble(v));
        bind(capture, r++, "Frame queue capacity", () -> "" + c.capture.queueCapacity, v -> c.capture.queueCapacity = Integer.parseInt(v));
        bind(capture, r++, "Loop files (true/false)", () -> "" + c.capture.loopFiniteSources, v -> c.capture.loopFiniteSources = Boolean.parseBoolean(v));

        GridPane proc = grid();
        r = 0;
        bind(proc, r++, "Analysis width px (restart)", () -> "" + c.processing.analysisWidth, v -> c.processing.analysisWidth = Integer.parseInt(v));
        bind(proc, r++, "Worker threads (restart)", () -> "" + c.processing.workerThreads, v -> c.processing.workerThreads = Integer.parseInt(v));
        bind(proc, r++, "Slow frame warning ms", () -> "" + c.processing.slowFrameMillis, v -> c.processing.slowFrameMillis = Long.parseLong(v));
        preview.setSelected(c.processing.previewEnabled);
        proc.add(preview, 0, r);

        GridPane cls = grid();
        r = 0;
        bind(cls, r++, "Smoothing window (frames)", () -> "" + c.classifier.windowSize, v -> c.classifier.windowSize = Integer.parseInt(v));
        bind(cls, r++, "Minimum confidence", () -> "" + c.classifier.minConfidence, v -> c.classifier.minConfidence = Double.parseDouble(v));
        bind(cls, r++, "Ambiguity margin", () -> "" + c.classifier.ambiguityMargin, v -> c.classifier.ambiguityMargin = Double.parseDouble(v));
        bind(cls, r++, "Frames to switch state", () -> "" + c.classifier.switchFrames, v -> c.classifier.switchFrames = Integer.parseInt(v));
        bind(cls, r++, "Idle threshold", () -> "" + c.classifier.idleThreshold, v -> c.classifier.idleThreshold = Double.parseDouble(v));
        bind(cls, r++, "Idle motion threshold", () -> "" + c.classifier.idleMotionThreshold, v -> c.classifier.idleMotionThreshold = Double.parseDouble(v));

        GridPane model = grid();
        r = 0;
        bind(model, r++, "Models directory", () -> c.model.modelsDir, v -> c.model.modelsDir = v);
        bind(model, r++, "Active model file (blank = newest)", () -> c.model.activeModel == null ? "" : c.model.activeModel,
                v -> c.model.activeModel = v.isBlank() ? null : v);
        bind(model, r++, "Detection confidence threshold", () -> "" + c.model.confidenceThreshold, v -> c.model.confidenceThreshold = Double.parseDouble(v));
        bind(model, r++, "NMS IoU threshold", () -> "" + c.model.nmsIouThreshold, v -> c.model.nmsIouThreshold = Double.parseDouble(v));

        Button save = new Button("Apply & save");
        save.getStyleClass().add("primary");
        save.setOnAction(e -> save());
        Button revert = new Button("Revert");
        revert.setOnAction(e -> load());
        root.getChildren().addAll(Fx.card("Capture", capture), Fx.card("Processing", proc), Fx.card("Activity classifier", cls),
                Fx.card("AI model", model), new javafx.scene.layout.HBox(8, save, revert, status));
        load();
    }

    private static GridPane grid() {
        GridPane g = new GridPane();
        g.setHgap(12);
        g.setVgap(6);
        return g;
    }

    private void bind(GridPane g, int row, String name, Supplier<String> get, Consumer<String> set) {
        TextField f = new TextField();
        f.setPrefColumnCount(28);
        Fx.row(g, row, name, f);
        bindings.add(new Binding(f, get, set));
    }

    private void load() {
        bindings.forEach(b -> b.field().setText(b.get().get()));
        preview.setSelected(ctx.config().processing.previewEnabled);
        status.setText("");
    }

    private void save() {
        AppConfig c = ctx.config();
        List<String> errors = new ArrayList<>();
        synchronized (c) {
            for (Binding b : bindings) {
                try {
                    b.set().accept(b.field().getText().trim());
                } catch (RuntimeException ex) {
                    errors.add("Invalid value '" + b.field().getText() + "'");
                }
            }
            c.processing.previewEnabled = preview.isSelected();
            errors.addAll(c.validate());
        }
        ctx.engine().setPreviewEnabled(c.processing.previewEnabled);
        try {
            ctx.configLoader().save(c);
            status.setText(errors.isEmpty() ? "Saved. Capture settings apply on next Start." : "Saved with corrections: " + errors);
        } catch (IOException ex) {
            status.setText("Save failed: " + ex.getMessage());
        }
        load();
        if (!errors.isEmpty()) status.setText("Saved with corrections: " + errors);
    }

    @Override public String title() { return "Settings"; }
    @Override public Node view() { return root; }
    @Override public void refresh(UiSnapshot s) {}
}
