package com.sbvision.ui.pages;

import com.sbvision.AppContext;
import com.sbvision.database.RecognitionRepository;
import com.sbvision.ui.Fx;
import com.sbvision.ui.Page;
import com.sbvision.ui.UiSnapshot;
import com.sbvision.vision.text.PixelTextReader;
import com.sbvision.world.LocationReading;
import com.sbvision.world.PlayerLocation;
import com.sbvision.world.WorldCatalog;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * The world as the app has seen it: the current area and coordinates, what the wiki says lives
 * there, every area visited with the events recorded in it, a map of located events, and a panel
 * to teach the HUD text reader characters it does not know yet.
 */
public final class WorldPage implements Page {
    private static final Color[] PALETTE = {Color.web("#ff6b6b"), Color.web("#4f8cff"), Color.web("#46d160"),
            Color.web("#ffa53a"), Color.web("#c77dff"), Color.web("#39c5ff"), Color.web("#ffd43b"), Color.web("#f783ac")};

    private final AppContext ctx;
    private final Executor background;
    private final VBox root = new VBox(12);
    private final Label area = new Label("Unknown area");
    private final Label detail = new Label("");
    private final Label wiki = new Label("");
    private final ListView<String> areas = new ListView<>();
    private final ComboBox<String> mapArea = new ComboBox<>();
    private final Canvas map = new Canvas(560, 360);
    private final Label mapInfo = new Label();
    private final GridPane teach = new GridPane();
    private final Label teachStatus = new Label();
    private final Label bankInfo = new Label();
    private LocationReading lastReading;
    private String shownArea = "";
    private long lastDbLoad;

    public WorldPage(AppContext ctx, Executor background) {
        this.ctx = ctx;
        this.background = background;
        area.getStyleClass().add("activity-big");
        detail.getStyleClass().add("mono");
        wiki.setWrapText(true);
        wiki.getStyleClass().add("muted");
        VBox here = new VBox(6, area, detail, wiki);

        areas.setPrefHeight(300);
        Button reload = new Button("Refresh from database");
        reload.setOnAction(e -> loadFromDb());
        mapArea.getItems().add("All areas");
        mapArea.getSelectionModel().select(0);
        mapArea.setOnAction(e -> loadMap());
        mapInfo.getStyleClass().add("muted");
        VBox mapBox = new VBox(6, new HBox(8, new Label("Area"), mapArea), map, mapInfo);

        Button grab = new Button("Grab current HUD lines");
        grab.setOnAction(e -> fillTeachRows());
        teach.setHgap(8);
        teach.setVgap(4);
        teachStatus.getStyleClass().add("muted");
        bankInfo.getStyleClass().add("muted");
        Label howto = new Label("""
                The location comes from reading the scoreboard (and the F3 screen for coordinates) with the \
                Minecraft font. Characters the reader has not seen show as '?'. Click Grab, type what each line \
                really says (use ? for icons) and press Learn: each character is then recognised exactly from \
                then on. Lines whose letter count does not match are skipped.""");
        howto.setWrapText(true);
        howto.getStyleClass().add("muted");
        ScrollPane teachScroll = new ScrollPane(teach);
        teachScroll.setFitToWidth(true);
        teachScroll.setPrefHeight(200);
        VBox teachBox = new VBox(8, howto, new HBox(8, grab, bankInfo), teachScroll, teachStatus);

        Node hereCard = Fx.card("Where you are", here);
        if (hereCard instanceof javafx.scene.layout.Region rg) { rg.setMinWidth(380); rg.setPrefWidth(420); rg.setMaxWidth(460); }
        wiki.setMaxWidth(420);
        Node teachCard = Fx.card("Teach the text reader", teachBox);
        HBox top = new HBox(12, hereCard, teachCard);
        HBox.setHgrow(teachCard, Priority.ALWAYS);
        HBox bottom = new HBox(12, Fx.card("Explored areas", new VBox(6, reload, areas)), Fx.card("Event map (F3 coordinates, X/Z)", mapBox));
        bottom.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        root.getChildren().addAll(top, bottom);
        updateBankInfo();
        drawMap(List.of());
    }

    @Override public String title() { return "World"; }
    @Override public Node view() { return root; }
    @Override public void onShow() { loadFromDb(); }

    @Override
    public void refresh(UiSnapshot s) {
        if (s.result() == null) return;
        long now = System.currentTimeMillis();
        if (now - lastDbLoad > 5000) { lastDbLoad = now; loadFromDb(); }
        if (s.result().locationReading() != null) lastReading = s.result().locationReading();
        PlayerLocation loc = s.result().location() == null ? PlayerLocation.UNKNOWN : s.result().location();
        area.setText(loc.area() == null ? "Unknown area" : loc.area());
        StringBuilder d = new StringBuilder();
        if (loc.island() != null && !loc.island().equals(loc.area())) d.append("Island: ").append(loc.island()).append('\n');
        if (loc.area() != null) d.append(String.format(Locale.ROOT, "Match confidence: %.2f%n", loc.areaConfidence()));
        d.append(loc.hasCoordinates()
                ? String.format(Locale.ROOT, "X %.1f   Y %s   Z %.1f", loc.x(), loc.y() == null ? "?" : String.format(Locale.ROOT, "%.1f", loc.y()), loc.z())
                : "Coordinates: open F3 to record them");
        if (ctx.engine().locationReader() == null) d.append("\nLocation reading is off (config: location.enabled)");
        else if (ctx.glyphBank().size() == 0) d.append("\nThe text reader knows no characters yet: teach it on the right");
        detail.setText(d.toString());
        String key = String.valueOf(loc.area());
        if (!key.equals(shownArea)) {
            shownArea = key;
            wiki.setText(describeArea(ctx.worldCatalog(), loc.area()));
        }
    }

    static String describeArea(WorldCatalog cat, String areaName) {
        if (areaName == null) return "";
        List<String> mobs = cat.mobsIn(areaName);
        var sea = cat.seaCreaturesNear(areaName);
        StringBuilder sb = new StringBuilder("From the wiki: ");
        if (mobs.isEmpty() && sea.isEmpty()) return sb.append("no mobs or sea creatures listed for this area.").toString();
        if (!mobs.isEmpty()) sb.append("mobs: ").append(String.join(", ", mobs)).append(". ");
        if (!sea.isEmpty()) {
            sb.append("Sea creatures: ");
            sb.append(String.join(", ", sea.stream().map(c -> c.name + (c.fluid == null ? "" : " (" + c.fluid + ")")).toList()));
            sb.append('.');
        }
        return sb.toString();
    }

    private void fillTeachRows() {
        teach.getChildren().clear();
        LocationReading r = lastReading;
        if (r == null) {
            teachStatus.setText("No HUD text read yet: start capture with the scoreboard visible.");
            return;
        }
        List<PixelTextReader.Line> lines = new ArrayList<>(r.scoreboardLines());
        lines.addAll(r.debugLines());
        int row = 0;
        for (PixelTextReader.Line l : lines) {
            if (l.glyphs().size() < 2) continue;
            Label read = new Label(l.text());
            read.getStyleClass().add("mono");
            TextField truth = new TextField(l.unknownCount() == 0 ? l.text() : "");
            truth.setPromptText("what it really says");
            truth.setPrefColumnCount(24);
            Button learn = new Button("Learn");
            learn.setOnAction(e -> learn(l, truth.getText()));
            teach.addRow(row++, read, truth, learn);
        }
        teachStatus.setText(row == 0 ? "No text lines found in the scoreboard or F3 regions." : row + " line(s) grabbed.");
    }

    private void learn(PixelTextReader.Line line, String text) {
        if (text == null || text.isBlank()) return;
        int added = PixelTextReader.learn(ctx.glyphBank(), line, text.strip(), "dashboard");
        if (added < 0) {
            teachStatus.setText("Not learned: \"" + text + "\" has a different number of characters than the " + line.glyphs().size()
                    + " glyphs read (spaces do not count), or conflicts with a known character.");
            return;
        }
        try {
            ctx.saveGlyphBank();
            teachStatus.setText("Learned " + added + " new glyph(s) from \"" + text + "\".");
        } catch (java.io.IOException ex) {
            teachStatus.setText("Learned, but saving the glyph bank failed: " + ex.getMessage());
        }
        updateBankInfo();
    }

    private void updateBankInfo() {
        bankInfo.setText(String.format(Locale.ROOT, "Font glyphs known: %d (%d characters) · areas in catalog: %d",
                ctx.glyphBank().size(), ctx.glyphBank().characterCount(), ctx.worldCatalog().size()));
    }

    private void loadFromDb() {
        background.execute(() -> {
            try {
                List<RecognitionRepository.AreaSummary> rows = ctx.recognitionRepository().areaSummaries();
                Platform.runLater(() -> {
                    areas.getItems().setAll(rows.isEmpty()
                            ? List.of("No areas recorded yet. Play with the scoreboard visible and capture running.")
                            : rows.stream().map(WorldPage::formatArea).toList());
                    String sel = mapArea.getValue();
                    mapArea.getItems().setAll("All areas");
                    rows.forEach(a -> mapArea.getItems().add(a.area()));
                    mapArea.getSelectionModel().select(sel != null && mapArea.getItems().contains(sel) ? sel : "All areas");
                    loadMap();
                });
            } catch (RuntimeException ex) {
                Platform.runLater(() -> areas.getItems().setAll("Database error: " + ex.getMessage()));
            }
        });
    }

    private static String formatArea(RecognitionRepository.AreaSummary a) {
        String island = a.island() == null || a.island().equals(a.area()) ? "" : " (" + a.island() + ")";
        String ev = a.eventCounts().isEmpty() ? "no events"
                : String.join(", ", a.eventCounts().entrySet().stream().limit(4).map(e -> e.getKey() + " " + e.getValue()).toList());
        return String.format(Locale.ROOT, "%s%s  ·  %d frames  ·  %s", a.area(), island, a.frames(), ev);
    }

    private void loadMap() {
        String sel = mapArea.getValue();
        String filter = sel == null || sel.equals("All areas") ? null : sel;
        background.execute(() -> {
            try {
                var pts = ctx.recognitionRepository().eventPoints(filter, 5000);
                Platform.runLater(() -> drawMap(pts));
            } catch (RuntimeException ex) {
                Platform.runLater(() -> mapInfo.setText("Database error: " + ex.getMessage()));
            }
        });
    }

    private void drawMap(List<RecognitionRepository.EventPoint> pts) {
        GraphicsContext g = map.getGraphicsContext2D();
        double w = map.getWidth(), h = map.getHeight();
        g.setFill(Color.web("#151822"));
        g.fillRect(0, 0, w, h);
        if (pts.isEmpty()) {
            g.setFill(Color.web("#8b93a7"));
            g.fillText("No located events yet. Events get coordinates while the F3 screen is open.", 16, h / 2);
            mapInfo.setText("");
            return;
        }
        double minX = pts.stream().mapToDouble(RecognitionRepository.EventPoint::x).min().orElse(0);
        double maxX = pts.stream().mapToDouble(RecognitionRepository.EventPoint::x).max().orElse(1);
        double minZ = pts.stream().mapToDouble(RecognitionRepository.EventPoint::z).min().orElse(0);
        double maxZ = pts.stream().mapToDouble(RecognitionRepository.EventPoint::z).max().orElse(1);
        double span = Math.max(16, Math.max(maxX - minX, maxZ - minZ)) * 1.1;
        double cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2, pad = 24;
        double scale = Math.min(w - 2 * pad, h - 2 * pad) / span;
        // grid every power-of-ten-ish blocks
        double step = Math.pow(10, Math.floor(Math.log10(span / 4)));
        g.setStroke(Color.web("#2a3040"));
        for (double gx = Math.floor((cx - span / 2) / step) * step; gx <= cx + span / 2; gx += step) {
            double px = w / 2 + (gx - cx) * scale;
            g.strokeLine(px, 0, px, h);
        }
        for (double gz = Math.floor((cz - span / 2) / step) * step; gz <= cz + span / 2; gz += step) {
            double pz = h / 2 + (gz - cz) * scale;
            g.strokeLine(0, pz, w, pz);
        }
        Map<String, Color> colors = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (var p : pts) {
            Color c = colors.computeIfAbsent(p.type(), k -> PALETTE[colors.size() % PALETTE.length]);
            counts.merge(p.type(), 1, Integer::sum);
            g.setFill(c);
            g.fillOval(w / 2 + (p.x() - cx) * scale - 3, h / 2 + (p.z() - cz) * scale - 3, 6, 6);
        }
        double ly = 14;
        for (var e : colors.entrySet()) {
            g.setFill(e.getValue());
            g.fillOval(8, ly - 8, 8, 8);
            g.setFill(Color.web("#d6dbe7"));
            g.fillText(e.getKey() + " (" + counts.get(e.getKey()) + ")", 20, ly);
            ly += 16;
        }
        mapInfo.setText(String.format(Locale.ROOT, "%d events · X %.0f..%.0f · Z %.0f..%.0f · grid %.0f blocks (north is up)",
                pts.size(), minX, maxX, minZ, maxZ, step));
    }
}
