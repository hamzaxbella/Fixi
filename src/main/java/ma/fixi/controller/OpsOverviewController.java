package ma.fixi.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ScrollPane.ScrollBarPolicy;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import ma.fixi.view.Navigator;
import ma.fixi.view.Page;
import ma.fixi.view.Route;
import ma.fixi.view.Session;
import ma.fixi.view.chart.BarChartView;
import ma.fixi.view.chart.ChartSupport;
import ma.fixi.view.chart.Charts;
import ma.fixi.view.chart.LineChartView;
import ma.fixi.view.component.Combos;
import ma.fixi.view.component.Dialogs;
import ma.fixi.view.component.Ui;
import ma.fixi.view.operator.OpsAnalytics;
import ma.fixi.view.operator.OpsAnalytics.CityRow;
import ma.fixi.view.operator.OpsAnalytics.Kpi;
import ma.fixi.view.operator.OpsDataset;
import ma.fixi.view.operator.OpsExporter.Report;
import ma.fixi.view.operator.OpsFilter;
import ma.fixi.view.operator.OpsFilterPanel;
import ma.fixi.view.operator.OpsFormat;
import ma.fixi.view.operator.OpsState;
import ma.fixi.view.operator.OpsUi;

/**
 * Vue d'ensemble du portail opérateur : barre de filtres, 6 indicateurs clés comparés à la période
 * précédente, évolution des demandes, répartition par statut, volume d'affaires, métiers, entonnoir
 * de conversion et performance par ville. Interface seule (données de démonstration).
 */
public class OpsOverviewController implements Page {

    private static final String[][] KPI_STYLE = {
            {"fth-inbox", "tile-lilac"}, {"fth-trending-up", "tile-green"}, {"fth-percent", "tile-blue"},
            {"fth-clock", "tile-amber"}, {"fth-star", "tile-amber"}, {"fth-alert-triangle", "tile-lilac"}};

    @FXML private ScrollPane scroll;
    @FXML private VBox toolbar;
    @FXML private FlowPane chipsRow;
    @FXML private GridPane kpiGrid;
    @FXML private StackPane rowA;
    @FXML private StackPane rowB;
    @FXML private StackPane rowC;

    /** Largeur de contenu sous laquelle la page passe en mise en page étroite (fenêtre minimale 1100 px). */
    private static final double NARROW_BELOW = 1000;
    private boolean narrow;
    private HBox periodSeg;
    private StackPane advStack;
    private javafx.scene.control.MenuButton export;

    private final ToggleGroup periodGroup = new ToggleGroup();
    private final ComboBox<String> cityCombo = new ComboBox<>();
    private final ComboBox<String> tradeCombo = new ComboBox<>();
    private final Label advancedCount = new Label();
    private boolean syncing;

    @FXML
    private void initialize() {
        scroll.setVbarPolicy(ScrollBarPolicy.AS_NEEDED);
        buildToolbar();
        layoutToolbar();
        scroll.widthProperty().addListener((o, a, b) -> {
            boolean n = b.doubleValue() < NARROW_BELOW;
            if (n != narrow) {
                narrow = n;
                layoutToolbar();
                refresh();
            }
        });
    }

    /** Barre d'outils sur une ligne, ou sur deux lignes en fenêtre étroite. */
    private void layoutToolbar() {
        if (narrow) {
            HBox first = new HBox(10, periodSeg, Ui.hSpacer(), export);
            HBox second = new HBox(10, cityCombo, tradeCombo, advStack);
            first.setAlignment(Pos.CENTER_LEFT);
            second.setAlignment(Pos.CENTER_LEFT);
            toolbar.getChildren().setAll(first, second);
        } else {
            HBox line = new HBox(10, periodSeg, cityCombo, tradeCombo, advStack, Ui.hSpacer(), export);
            line.setAlignment(Pos.CENTER_LEFT);
            toolbar.getChildren().setAll(line);
        }
    }

    /** Cartes côte à côte, ou empilées en fenêtre étroite. */
    private void setRow(StackPane holder, javafx.scene.Node... cards) {
        javafx.scene.layout.Pane box = narrow ? new VBox(16, cards) : new HBox(16, cards);
        holder.getChildren().setAll(box);
    }

    @Override
    public void onShow(Route route, Object param) {
        Navigator.setHeader("Bonjour, " + Session.user().getFirstName() + " !",
                "Pilotage de la plateforme : indicateurs clés et tendances de l'activité");
        refresh();
    }

    private void buildToolbar() {
        HBox seg = new HBox();
        seg.getStyleClass().add("segmented");
        for (OpsFilter.Period p : OpsFilter.Period.values()) {
            if (p == OpsFilter.Period.CUSTOM) continue;
            ToggleButton t = new ToggleButton(p.getLabel());
            t.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            t.setUserData(p);
            t.setToggleGroup(periodGroup);
            t.setOnAction(e -> {
                if (!t.isSelected()) {
                    t.setSelected(true);
                    return;
                }
                OpsState.filter().setPeriod(p);
                refresh();
            });
            seg.getChildren().add(t);
        }

        List<String> cities = new ArrayList<>();
        cities.add(null);
        cities.addAll(OpsDataset.CITIES);
        cityCombo.getItems().setAll(cities);
        Combos.labels(cityCombo, s -> s, "Toutes les villes");
        cityCombo.setPrefWidth(170);
        cityCombo.setMinWidth(150);
        cityCombo.valueProperty().addListener((o, a, b) -> quickSet(OpsState.filter().getCities(), b));

        List<String> trades = new ArrayList<>();
        trades.add(null);
        trades.addAll(OpsDataset.TRADES);
        tradeCombo.getItems().setAll(trades);
        Combos.labels(tradeCombo, s -> s, "Tous les métiers");
        tradeCombo.setPrefWidth(170);
        tradeCombo.setMinWidth(150);
        tradeCombo.valueProperty().addListener((o, a, b) -> quickSet(OpsState.filter().getTrades(), b));

        Button advanced = Ui.button("Filtres avancés", "btn-ghost", "fth-sliders");
        advancedCount.getStyleClass().add("badge-count");
        advanced.setContentDisplay(javafx.scene.control.ContentDisplay.LEFT);
        HBox advBox = new HBox(advanced);
        advStack = new StackPane(advBox, advancedCount);
        StackPane.setAlignment(advancedCount, Pos.TOP_RIGHT);
        StackPane.setMargin(advancedCount, new javafx.geometry.Insets(-7, -7, 0, 0));
        advanced.setOnAction(e -> openAdvanced());

        export = OpsUi.exportMenu(toolbar, Report.SUMMARY, Report.CITIES);
        periodSeg = seg;
    }

    /** Ville ou métier unique choisi dans la barre rapide (remplace la sélection). */
    private void quickSet(java.util.Set<String> set, String value) {
        if (syncing) return;
        set.clear();
        if (value != null) set.add(value);
        refresh();
    }

    private void openAdvanced() {
        Dialogs.Handle[] handle = new Dialogs.Handle[1];
        OpsFilterPanel panel = new OpsFilterPanel(OpsState.filter(), f -> {
            OpsState.setFilter(f);
            handle[0].close();
            refresh();
        }, true);
        panel.getStyleClass().add("filter-panel-dialog");
        panel.setPrefSize(580, 560);
        panel.setMaxHeight(560);
        handle[0] = Dialogs.show(toolbar, "Filtres avancés", panel, List.of(), 640);
    }

    /** Recalcule tout l'écran à partir du filtre courant. */
    public void refresh() {
        OpsFilter f = OpsState.filter();
        syncing = true;
        periodGroup.getToggles().forEach(t -> t.setSelected(t.getUserData() == f.getPeriod()));
        cityCombo.setValue(f.getCities().size() == 1 ? f.getCities().iterator().next() : null);
        tradeCombo.setValue(f.getTrades().size() == 1 ? f.getTrades().iterator().next() : null);
        syncing = false;
        int adv = f.advancedCount();
        advancedCount.setText(String.valueOf(adv));
        advancedCount.setVisible(adv > 0);

        OpsUi.renderChips(chipsRow, f, this::refresh);
        OpsAnalytics a = OpsState.analytics();
        showKpis(a.kpis());
        showRowA(a);
        showRowB(a);
        showRowC(a);
    }

    private void showKpis(List<Kpi> kpis) {
        int cols = narrow ? 2 : 3;
        kpiGrid.getChildren().clear();
        kpiGrid.getColumnConstraints().clear();
        for (int i = 0; i < cols; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / cols);
            kpiGrid.getColumnConstraints().add(cc);
        }
        for (int i = 0; i < kpis.size(); i++) {
            kpiGrid.add(OpsUi.kpiTile(kpis.get(i), KPI_STYLE[i][0], KPI_STYLE[i][1]), i % cols, i / cols);
        }
    }

    private void showRowA(OpsAnalytics a) {
        OpsAnalytics.TimeSeries ts = a.requestsOverTime();
        List<LineChartView.Series> series = new ArrayList<>();
        int slot = 1;
        for (Map.Entry<String, double[]> e : ts.series().entrySet()) {
            series.add(new LineChartView.Series(e.getKey(), slot == 1 ? "Reçues" : "Terminées", e.getValue(), slot++));
        }
        LineChartView line = new LineChartView();
        line.setData(ts.labels(), ts.tooltips(), series, OpsFormat::count, OpsFormat::count);
        line.setPrefHeight(270);
        VBox lineCard = OpsUi.card("Évolution des demandes", OpsState.filter().periodLabel(OpsState.today())
                        + "  ·  " + ts.granularity().getLabel() + "  ·  demandes terminées selon leur date de création",
                new VBox(12, ChartSupport.legend(List.copyOf(ts.series().keySet()), true), line));
        lineCard.setPrefWidth(640);

        long disputes = a.records().stream().filter(ma.fixi.view.operator.OpsRecord::isDisputed).count();
        Label disputeText = Ui.label(disputes == 0 ? "Aucun litige ouvert sur la période."
                : OpsFormat.count(disputes) + (disputes > 1 ? " litiges ouverts à suivre." : " litige ouvert à suivre."),
                "semibold");
        disputeText.setWrapText(true);
        Button disputeBtn = Ui.button("Voir les litiges", "btn-secondary", "fth-arrow-right");
        disputeBtn.getStyleClass().add("btn-small");
        disputeBtn.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        disputeBtn.setDisable(disputes == 0);
        disputeBtn.setOnAction(e -> {
            OpsState.filter().getStatuses().clear();
            OpsState.filter().getStatuses().add(ma.fixi.model.RequestStatus.DISPUTED);
            Navigator.goTo(Route.OPS_ACTIVITY);
        });
        HBox disputeHead = new HBox(10, Ui.icon("fth-alert-triangle", 18, "icon-primary"), disputeText);
        disputeHead.setAlignment(Pos.CENTER_LEFT);
        VBox disputeBox = new VBox(10, disputeHead, disputeBtn);
        disputeBox.getStyleClass().add("ops-callout");
        VBox statusBody = new VBox(18, Charts.segmentedBar(a.byStatusGroup()), Ui.vSpacer(), disputeBox);
        VBox.setVgrow(statusBody, Priority.ALWAYS);
        VBox statusCard = OpsUi.card("Répartition par statut",
                OpsFormat.count(a.records().size()) + " demandes sur la période", statusBody);
        statusCard.setPrefWidth(340);
        statusCard.setMinWidth(320);
        setRow(rowA, lineCard, statusCard);
    }

    private void showRowB(OpsAnalytics a) {
        OpsAnalytics.TimeSeries ts = a.revenueOverTime();
        BarChartView bars = new BarChartView();
        bars.setData("Volume d'affaires", ts.labels(), ts.tooltips(), ts.series().values().iterator().next(),
                OpsFormat::axisMad, OpsFormat::mad);
        bars.setPrefHeight(250);
        double[] rv = ts.series().values().iterator().next();
        String last = rv.length == 0 ? "" : "  ·  dernière période : " + OpsFormat.mad(rv[rv.length - 1]);
        VBox revenueCard = OpsUi.card("Volume d'affaires",
                "Montant des devis acceptés, " + ts.granularity().getLabel() + last, bars);
        revenueCard.setPrefWidth(500);

        VBox tradeCard = OpsUi.card("Demandes par métier", "Classées par nombre de demandes",
                Charts.rankedBars(a.byTrade(), OpsFormat::count));
        tradeCard.setPrefWidth(480);
        setRow(rowB, revenueCard, tradeCard);
    }

    private void showRowC(OpsAnalytics a) {
        var steps = a.funnel();
        double first = steps.get(0).value();
        double done = steps.get(3).value();
        Label overall = Ui.label(first == 0 ? "—" : OpsFormat.percent(done / first * 100), "kpi-value");
        overall.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        Label overallText = Ui.label("des demandes reçues aboutissent à des travaux terminés.", "text-muted");
        overallText.setWrapText(true);
        HBox overallBox = new HBox(14, overall, overallText);
        overallBox.setAlignment(Pos.CENTER_LEFT);
        overallBox.getStyleClass().add("ops-callout");
        VBox funnelBody = new VBox(18, Charts.funnel(steps), Ui.vSpacer(), overallBox);
        VBox.setVgrow(funnelBody, Priority.ALWAYS);
        VBox funnelCard = OpsUi.card("Entonnoir de conversion", "De la demande à l'évaluation", funnelBody);
        funnelCard.setPrefWidth(400);
        funnelCard.setMinWidth(360);

        Button seeAll = Ui.button("Voir les interventions", "btn-ghost", "fth-arrow-right");
        seeAll.getStyleClass().add("btn-small");
        seeAll.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        seeAll.setOnAction(e -> Navigator.goTo(Route.OPS_ACTIVITY));
        VBox cityCard = OpsUi.card("Performance par ville", "Triées par nombre de demandes", cityTable(a.byCity()), seeAll);
        cityCard.setPrefWidth(600);
        setRow(rowC, funnelCard, cityCard);
    }

    private GridPane cityTable(List<CityRow> rows) {
        GridPane g = new GridPane();
        g.getStyleClass().add("ops-table");
        String[] heads = {"VILLE", "DEM.", "VOLUME", "CONV.", "RÉPONSE", "NOTE"};
        double[] widths = {21, 11, 22, 15, 15, 16};
        for (int i = 0; i < heads.length; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(widths[i]);
            cc.setHalignment(i == 0 ? javafx.geometry.HPos.LEFT : javafx.geometry.HPos.RIGHT);
            g.getColumnConstraints().add(cc);
            Label h = Ui.label(heads[i], "ops-th");
            h.setMaxWidth(Double.MAX_VALUE);
            h.setAlignment(i == 0 ? Pos.CENTER_LEFT : Pos.CENTER_RIGHT);
            g.add(h, i, 0);
        }
        int r = 1;
        for (CityRow c : rows) {
            String[] cells = {c.city(), OpsFormat.count(c.requests()), OpsFormat.madCompact(c.revenue()),
                    OpsFormat.percent(c.conversion()), OpsFormat.hours(c.avgResponse()),
                    c.avgRating() > 0 ? String.format(java.util.Locale.FRANCE, "%.2f", c.avgRating()) : "—"};
            for (int i = 0; i < cells.length; i++) {
                Label l = new Label(cells[i]);
                if (i == 5 && c.avgRating() > 0) {
                    l.setGraphic(Ui.icon("fth-star", 13, "icon-star"));
                    l.setGraphicTextGap(5);
                }
                l.getStyleClass().addAll("ops-td", i == 0 ? "semibold" : "ops-td-num");
                l.setMaxWidth(Double.MAX_VALUE);
                l.setAlignment(i == 0 ? Pos.CENTER_LEFT : Pos.CENTER_RIGHT);
                g.add(l, i, r);
            }
            r++;
        }
        HBox.setHgrow(g, Priority.ALWAYS);
        return g;
    }
}
