package com.sbvision.ui;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.util.Locale;

/** Small JavaFX helpers. */
public final class Fx {
    private Fx() {}

    public static Label label(String text, String style) {
        Label l = new Label(text);
        if (style != null) l.getStyleClass().add(style);
        return l;
    }

    public static VBox card(String title, Node... content) {
        VBox box = new VBox(8);
        box.getStyleClass().add("card");
        box.setPadding(new Insets(12));
        box.getChildren().add(label(title, "card-title"));
        box.getChildren().addAll(content);
        return box;
    }

    public static void row(GridPane g, int r, String name, Node value) {
        Label l = label(name, "muted");
        l.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        g.add(l, 0, r);
        g.add(value, 1, r);
    }

    public static String pct(double v) { return String.format(Locale.ROOT, "%.0f%%", v * 100); }
    public static String f1(double v) { return String.format(Locale.ROOT, "%.1f", v); }
    public static String f2(double v) { return String.format(Locale.ROOT, "%.2f", v); }

    public static String duration(long millis) {
        long s = millis / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%dh %02dm", s / 3600, (s % 3600) / 60)
                : String.format(Locale.ROOT, "%dm %02ds", s / 60, s % 60);
    }
}
