package com.sbvision.ui.pages;

import com.sbvision.AppContext;
import com.sbvision.market.MarketData;
import com.sbvision.market.MarketIntelligence;
import com.sbvision.ui.Fx;
import com.sbvision.ui.Page;
import com.sbvision.ui.UiSnapshot;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Market intelligence dashboard: prices, spreads, volumes and best-profit items. */
public final class MarketPage implements Page {
    private static final DateTimeFormatter T = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final AppContext ctx;
    private final VBox root = new VBox(12);

    // Summary labels
    private final Label totalTracked = Fx.label("0", null);
    private final Label liveApiCount = Fx.label("0", null);
    private final Label estimatedCount = Fx.label("0", null);

    // Table
    private final TableView<MarketData> table = new TableView<>();
    private final ObservableList<MarketData> tableData = FXCollections.observableArrayList();

    // Best profit list
    private final VBox profitList = new VBox(4);

    private final Timeline refreshTimer;

    @SuppressWarnings("unchecked")
    public MarketPage(AppContext ctx) {
        this.ctx = ctx;

        // --- Summary card ---
        GridPane summaryGrid = new GridPane();
        summaryGrid.setHgap(16);
        summaryGrid.setVgap(6);
        Fx.row(summaryGrid, 0, "Total tracked items", totalTracked);
        Fx.row(summaryGrid, 1, "Live API data", liveApiCount);
        Fx.row(summaryGrid, 2, "Estimated prices", estimatedCount);

        Button refreshBtn = new Button("Refresh");
        refreshBtn.getStyleClass().add("primary");
        refreshBtn.setOnAction(e -> refreshMarket());

        HBox summaryRow = new HBox(16, summaryGrid, refreshBtn);
        summaryRow.setAlignment(Pos.CENTER_LEFT);
        VBox summaryCard = Fx.card("Market Summary", summaryRow);

        // --- Price table ---
        TableColumn<MarketData, String> nameCol = new TableColumn<>("Item Name");
        nameCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().itemId()));
        nameCol.setPrefWidth(130);

        TableColumn<MarketData, Number> buyCol = new TableColumn<>("Buy Price");
        buyCol.setCellValueFactory(d -> new SimpleDoubleProperty(d.getValue().buyPrice()));
        buyCol.setPrefWidth(90);

        TableColumn<MarketData, Number> sellCol = new TableColumn<>("Sell Price");
        sellCol.setCellValueFactory(d -> new SimpleDoubleProperty(d.getValue().sellPrice()));
        sellCol.setPrefWidth(90);

        TableColumn<MarketData, Number> spreadCol = new TableColumn<>("Spread");
        spreadCol.setCellValueFactory(d -> new SimpleDoubleProperty(d.getValue().spread()));
        spreadCol.setPrefWidth(80);

        TableColumn<MarketData, Number> buyVolCol = new TableColumn<>("Buy Vol");
        buyVolCol.setCellValueFactory(d -> new SimpleDoubleProperty(d.getValue().buyVolume()));
        buyVolCol.setPrefWidth(80);

        TableColumn<MarketData, Number> sellVolCol = new TableColumn<>("Sell Vol");
        sellVolCol.setCellValueFactory(d -> new SimpleDoubleProperty(d.getValue().sellVolume()));
        sellVolCol.setPrefWidth(80);

        TableColumn<MarketData, String> sourceCol = new TableColumn<>("Source");
        sourceCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().source().name()));
        sourceCol.setPrefWidth(100);

        TableColumn<MarketData, String> updatedCol = new TableColumn<>("Last Updated");
        updatedCol.setCellValueFactory(d -> new SimpleStringProperty(
                LocalTime.ofInstant(d.getValue().lastUpdated(), ZoneId.systemDefault()).format(T)));
        updatedCol.setPrefWidth(100);

        table.getColumns().addAll(nameCol, buyCol, sellCol, spreadCol, buyVolCol, sellVolCol, sourceCol, updatedCol);
        table.setItems(tableData);
        table.setPrefHeight(360);

        VBox tableCard = Fx.card("All Tracked Items", table);
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        // --- Best profit card ---
        VBox profitCard = Fx.card("Best Profit (Top 5 by est. coins/hr)", profitList);

        // --- Layout ---
        root.getChildren().addAll(summaryCard, tableCard, profitCard);
        root.setPadding(new Insets(4));

        // Auto-refresh every 2 seconds
        refreshTimer = new Timeline(new KeyFrame(Duration.seconds(2), e -> refreshMarket()));
        refreshTimer.setCycleCount(Timeline.INDEFINITE);
    }

    @Override public String title() { return "Market"; }
    @Override public Node view() { return root; }

    @Override
    public void onShow() {
        refreshTimer.play();
        refreshMarket();
    }

    @Override
    public void refresh(UiSnapshot s) {
        // Uses its own timer for market-specific refresh.
    }

    private void refreshMarket() {
        try {
            MarketIntelligence mi = ctx.marketIntelligence();
            if (mi == null) return;

            Map<String, MarketData> prices = mi.allPrices();

            // Update summary
            long total = prices.size();
            long live = prices.values().stream()
                    .filter(d -> d.source() == MarketData.DataSource.BAZAAR_API
                            || d.source() == MarketData.DataSource.AUCTION_API)
                    .count();
            long estimated = prices.values().stream()
                    .filter(d -> d.source() == MarketData.DataSource.ESTIMATED)
                    .count();

            totalTracked.setText(String.valueOf(total));
            liveApiCount.setText(String.valueOf(live));
            estimatedCount.setText(String.valueOf(estimated));

            // Update table
            List<MarketData> sorted = prices.values().stream()
                    .sorted(Comparator.comparing(MarketData::itemId))
                    .toList();
            tableData.setAll(sorted);

            // Update best profit - estimate coins/hr using sell price * assumed collection rate
            // Use knowledge base collection rates where available
            profitList.getChildren().clear();
            List<MarketData> byProfit = prices.values().stream()
                    .sorted(Comparator.comparingDouble(d -> -estimateCoinsPerHour((MarketData) d)))
                    .limit(5)
                    .toList();

            int rank = 1;
            for (MarketData d : byProfit) {
                double cph = estimateCoinsPerHour(d);
                String text = String.format(Locale.ROOT, "%d. %s - Sell: %.1f, Spread: %.1f (~%,.0f coins/hr)",
                        rank++, d.itemId(), d.sellPrice(), d.spread(), cph);
                Label l = Fx.label(text, null);
                profitList.getChildren().add(l);
            }
        } catch (RuntimeException e) {
            // Silently handle refresh errors
        }
    }

    /**
     * Rough estimate of coins/hr for a market item.
     * Uses the knowledge base collection rate if available, otherwise assumes a default.
     */
    private double estimateCoinsPerHour(MarketData d) {
        double sellPrice = d.sellPrice();
        // Try to get collection rate from knowledge base (per-second rate * 3600)
        var item = ctx.knowledgeBase().item(d.itemId());
        if (item.isPresent()) {
            return sellPrice * item.get().averageCollectionRate() * 3600;
        }
        // Fallback: assume a modest default collection rate
        return sellPrice * 500;
    }
}
