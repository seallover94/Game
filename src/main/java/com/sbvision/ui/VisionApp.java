package com.sbvision.ui;

import com.sbvision.AppContext;
import com.sbvision.capture.CapturePipeline;
import com.sbvision.config.ConfigLoader;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.ui.pages.ActivityPage;
import com.sbvision.ui.pages.AnalyticsPage;
import com.sbvision.ui.pages.DashboardPage;
import com.sbvision.ui.pages.DatasetPage;
import com.sbvision.ui.pages.SettingsPage;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * JavaFX dashboard. The recognition engine runs on its own threads; the UI polls the latest
 * result on a fixed 8 Hz timeline, so a slow engine can never flood or freeze the FX thread.
 */
public final class VisionApp extends Application {
    private static final Logger LOG = LoggerFactory.getLogger(VisionApp.class);
    private static final int[] ICON_SIZES = {16, 24, 32, 48, 64, 128, 256, 512};
    private AppContext ctx;
    private final ExecutorService background = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ui-background");
        t.setDaemon(true);
        return t;
    });
    private List<Page> pages;
    private Page current;
    private RecognitionResult lastShown;
    private Timeline ticker;

    public static void launchApp(String[] args) { Application.launch(VisionApp.class, args); }

    @Override
    public void start(Stage stage) {
        try {
            ctx = new AppContext(new ConfigLoader(Path.of(System.getProperty("sbvision.config", ConfigLoader.DEFAULT_PATH.toString()))), true);
        } catch (RuntimeException e) {
            LOG.error("Startup failed", e);
            new Alert(Alert.AlertType.ERROR, "Startup failed: " + e.getMessage()).showAndWait();
            Platform.exit();
            return;
        }
        java.util.List<Page> list = new java.util.ArrayList<>();
        list.add(new DashboardPage(ctx));
        java.util.Map<Activity, String> descriptions = new java.util.LinkedHashMap<>();
        descriptions.put(Activity.COMBAT, "Mob nametags with health (\"[Lv5] Zombie 100/100\u2764\"), damage numbers appearing, "
                + "boss bars and red hurt flashes. Model labels: mob, zombie, damage_number, boss_bar, slayer_boss\u2026");
        descriptions.put(Activity.FISHING, "Water or lava coverage, the red/white bobber (tracked for cast / dip / reel-in), "
                + "the red \"!!!\" bite alert, catch messages and sea creatures spawning. Model labels: bobber, bite_alert, sea_creature\u2026");
        descriptions.put(Activity.MINING, "Gemstone veins, mithril, stone-dominated enclosed scenes and block-breaking change at the crosshair.");
        descriptions.put(Activity.FARMING, "Crop colours, dominant crop type, farmland and harvesting at the crosshair.");
        descriptions.forEach((a, d) -> { if (AppContext.isEnabled(ctx.config(), a)) list.add(new ActivityPage(ctx, a, d)); });
        list.add(new com.sbvision.ui.pages.WorldPage(ctx, background));
        list.add(new AnalyticsPage(ctx, background));
        list.add(new DatasetPage(ctx, background));
        list.add(new SettingsPage(ctx));
        pages = List.copyOf(list);

        BorderPane root = new BorderPane();
        root.getStyleClass().add("root-pane");
        root.setTop(topBar());
        Page first = pages.stream().filter(p -> p.title().equalsIgnoreCase(System.getProperty("sbvision.page", "")))
                .findFirst().orElse(pages.get(0));
        root.setLeft(nav(root, first));
        show(root, first);

        Scene scene = new Scene(root, 1320, 900);
        var css = VisionApp.class.getResource("/ui/dashboard.css");
        if (css != null) scene.getStylesheets().add(css.toExternalForm());
        stage.setTitle("SkyBlock Vision AI");
        for (int size : ICON_SIZES) {
            var icon = VisionApp.class.getResource("/ui/icons/icon-" + size + ".png");
            if (icon != null) stage.getIcons().add(new Image(icon.toExternalForm()));
        }
        stage.setScene(scene);
        stage.show();

        ticker = new Timeline(new KeyFrame(Duration.millis(125), e -> tick()));
        ticker.setCycleCount(Timeline.INDEFINITE);
        ticker.play();
    }

    private HBox topBar() {
        Label title = Fx.label("SkyBlock Vision AI", "app-title");
        TextField source = new TextField(System.getProperty("sbvision.source", ctx.config().capture.source));
        source.setPrefColumnCount(30);
        Button start = new Button("Start");
        start.getStyleClass().add("primary");
        Button stop = new Button("Stop");
        start.setOnAction(e -> {
            String spec = source.getText().trim();
            start.setDisable(true);
            background.execute(() -> {
                try {
                    ctx.start(spec);
                } catch (Exception ex) {
                    LOG.warn("Start failed: {}", ex.getMessage());
                    Platform.runLater(() -> new Alert(Alert.AlertType.ERROR, "Cannot start capture:\n" + ex.getMessage()).show());
                } finally {
                    Platform.runLater(() -> start.setDisable(false));
                }
            });
        });
        stop.setOnAction(e -> background.execute(ctx::stop));
        if (Boolean.getBoolean("sbvision.autostart")) Platform.runLater(start::fire);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox bar = new HBox(10, title, spacer, Fx.label("Source", "muted"), source, start, stop);
        bar.getStyleClass().add("top-bar");
        bar.setPadding(new Insets(10, 16, 10, 16));
        return bar;
    }

    private VBox nav(BorderPane root, Page first) {
        VBox nav = new VBox(4);
        nav.getStyleClass().add("nav");
        nav.setPadding(new Insets(12, 8, 12, 8));
        ToggleGroup group = new ToggleGroup();
        for (Page p : pages) {
            ToggleButton b = new ToggleButton(p.title());
            b.setToggleGroup(group);
            b.setMaxWidth(Double.MAX_VALUE);
            b.getStyleClass().add("nav-button");
            b.setOnAction(e -> { show(root, p); b.setSelected(true); });
            if (p == first) b.setSelected(true);
            nav.getChildren().add(b);
        }
        nav.setPrefWidth(150);
        return nav;
    }

    private void show(BorderPane root, Page p) {
        current = p;
        ScrollPane sp = new ScrollPane(p.view());
        sp.setFitToWidth(true);
        sp.setPadding(new Insets(12));
        root.setCenter(sp);
        p.onShow();
    }

    private void tick() {
        try {
            RecognitionResult r = ctx.latestResult();
            boolean fresh = r != null && r != lastShown;
            lastShown = r;
            CapturePipeline pl = ctx.pipeline();
            UiSnapshot s = new UiSnapshot(r, fresh, ctx.engine().performance().snapshot(), ctx.systemMonitor().sample(),
                    ctx.modelManager().status(), ctx.captureStatus(),
                    pl == null ? 0 : pl.capturedCount(), pl == null ? 0 : pl.droppedCount(), pl == null ? 0 : pl.queueSize());
            // Dashboard + the visible page; activity pages keep their own timelines so refresh them all.
            for (Page p : pages) {
                if (p == current || p instanceof ActivityPage) p.refresh(s);
            }
        } catch (RuntimeException e) {
            LOG.warn("UI refresh failed: {}", e.toString());
        }
    }

    @Override
    public void stop() {
        if (ticker != null) ticker.stop();
        background.shutdownNow();
        if (ctx != null) ctx.close();
    }
}
