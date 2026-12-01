package ma.fixi.controller;

import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import ma.fixi.util.Formats;
import ma.fixi.view.Page;
import ma.fixi.view.Route;
import ma.fixi.view.component.Combos;
import ma.fixi.view.component.Dialogs;
import ma.fixi.view.component.Ui;
import ma.fixi.view.operator.OpsAnalytics;
import ma.fixi.view.operator.OpsExporter.Format;
import ma.fixi.view.operator.OpsExporter.Report;
import ma.fixi.view.operator.OpsFilterPanel;
import ma.fixi.view.operator.OpsFormat;
import ma.fixi.view.operator.OpsRecord;
import ma.fixi.view.operator.OpsState;
import ma.fixi.view.operator.OpsUi;

/**
 * Interventions : panneau de filtres avancés à gauche, synthèse chiffrée et tableau triable à droite.
 * Double-clic sur une ligne : fiche détaillée. Exports CSV et PDF des lignes filtrées.
 */
public class OpsActivityController implements Page {

    private enum Sort {
        RECENT("Plus récentes", Comparator.comparing(OpsRecord::createdAt).reversed()),
        AMOUNT("Montant décroissant", Comparator.comparingDouble(OpsRecord::amount).reversed()),
        RESPONSE("Délai de réponse le plus long", Comparator.comparingDouble(OpsRecord::firstResponseHours).reversed()),
        RATING("Note la plus basse", Comparator.comparingInt((OpsRecord r) -> r.isRated() ? r.rating() : 9));

        final String label;
        final Comparator<OpsRecord> comparator;

        Sort(String label, Comparator<OpsRecord> comparator) {
            this.label = label;
            this.comparator = comparator;
        }
    }

    @FXML private HBox root;
    @FXML private VBox filterBox;
    @FXML private HBox summaryRow;
    @FXML private FlowPane chipsRow;
    @FXML private HBox tableToolbar;
    @FXML private TableView<OpsRecord> table;

    private final ComboBox<Sort> sortCombo = new ComboBox<>();
    private final Label countLabel = new Label();
    /** En fenêtre étroite, le panneau latéral est remplacé par un bouton qui l'ouvre en dialogue. */
    private final Button filtersButton = Ui.button("Filtres avancés", "btn-ghost", "fth-sliders");
    private boolean narrow;

    @FXML
    private void initialize() {
        buildColumns();
        sortCombo.getItems().setAll(Sort.values());
        Combos.labels(sortCombo, s -> s.label, null);
        sortCombo.setValue(Sort.RECENT);
        sortCombo.valueProperty().addListener((o, a, b) -> refresh());
        countLabel.getStyleClass().add("text-muted");
        Button csv = Ui.button("CSV", "btn-ghost", "fth-grid");
        csv.setOnAction(e -> OpsUi.export(table, Report.INTERVENTIONS, Format.CSV, null));
        Button pdf = Ui.button("PDF", "btn-secondary", "fth-file-text");
        pdf.setOnAction(e -> OpsUi.export(table, Report.INTERVENTIONS, Format.PDF, null));
        Label sortLabel = Ui.label("Trier :", "text-subtle");
        filtersButton.setOnAction(e -> openFiltersDialog());
        filtersButton.setVisible(false);
        filtersButton.setManaged(false);
        tableToolbar.getChildren().setAll(filtersButton, countLabel, Ui.hSpacer(), sortLabel, sortCombo, csv, pdf);
        root.widthProperty().addListener((o, a, b) -> setNarrow(b.doubleValue() < 1000));
        tableToolbar.setAlignment(Pos.CENTER_LEFT);
        table.setPlaceholder(Ui.emptyState("fth-filter", "Aucune intervention",
                "Aucune demande ne correspond à ces filtres. Élargissez la période ou retirez un critère.", null));
        table.setRowFactory(tv -> {
            TableRow<OpsRecord> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) {
                    showDetails(row.getItem());
                }
            });
            return row;
        });
    }

    @Override
    public void onShow(Route route, Object param) {
        refresh();
    }

    private void setNarrow(boolean n) {
        if (n == narrow) return;
        narrow = n;
        filterBox.setVisible(!n);
        filterBox.setManaged(!n);
        filtersButton.setVisible(n);
        filtersButton.setManaged(n);
    }

    private void openFiltersDialog() {
        Dialogs.Handle[] handle = new Dialogs.Handle[1];
        OpsFilterPanel panel = new OpsFilterPanel(OpsState.filter(), f -> {
            OpsState.setFilter(f);
            handle[0].close();
            refresh();
        }, true);
        panel.getStyleClass().add("filter-panel-dialog");
        panel.setPrefSize(580, 520);
        panel.setMaxHeight(520);
        handle[0] = Dialogs.show(table, "Filtres avancés", panel, List.of(), 640);
    }

    private void buildPanel() {
        OpsFilterPanel panel = new OpsFilterPanel(OpsState.filter(), f -> {
            OpsState.setFilter(f);
            refresh();
        }, false);
        panel.getStyleClass().add("card");
        VBox.setVgrow(panel, Priority.ALWAYS);
        filterBox.getChildren().setAll(panel);
    }

    /** Recalcule la synthèse et le tableau à partir du filtre courant. */
    public void refresh() {
        buildPanel();
        OpsAnalytics a = OpsState.analytics();
        List<OpsRecord> rows = a.records().stream().sorted(sortCombo.getValue().comparator).toList();
        table.getItems().setAll(rows);
        countLabel.setText(OpsFormat.count(rows.size()) + (rows.size() > 1 ? " interventions" : " intervention"));
        countLabel.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        OpsUi.renderChips(chipsRow, OpsState.filter(), this::refresh);

        double revenue = rows.stream().mapToDouble(OpsRecord::amount).sum();
        long won = rows.stream().filter(OpsRecord::isWon).count();
        double rating = rows.stream().filter(OpsRecord::isRated).mapToInt(OpsRecord::rating).average().orElse(0);
        summaryRow.getChildren().setAll(
                stat(OpsFormat.count(rows.size()), "Interventions"),
                stat(OpsFormat.madCompact(revenue), "Volume d'affaires"),
                stat(won == 0 ? "—" : OpsFormat.mad(revenue / won), "Panier moyen"),
                stat(OpsFormat.rating(rating), "Note moyenne"));
    }

    private VBox stat(String value, String label) {
        VBox box = new VBox(2, Ui.label(value, "mini-stat-value"), Ui.label(label, "text-subtle"));
        box.setAlignment(Pos.CENTER_LEFT);
        box.getStyleClass().addAll("card", "mini-stat");
        HBox.setHgrow(box, Priority.ALWAYS);
        box.setMaxWidth(Double.MAX_VALUE);
        box.setPrefWidth(0);
        return box;
    }

    private void buildColumns() {
        table.getColumns().setAll(
                twoLine("RÉFÉRENCE · DATE", 122, OpsRecord::reference, r -> Formats.date(r.createdAt()), "semibold"),
                twoLine("MÉTIER · VILLE", 124, OpsRecord::trade, OpsRecord::city, "medium"),
                statusColumn(),
                col("MONTANT", 100, r -> r.isWon() ? OpsFormat.mad(r.amount()) : "—", "col-right"),
                col("NOTE", 54, r -> r.isRated() ? r.rating() + " ★" : "—", "col-right"),
                col("ARTISAN", 120, OpsRecord::artisan, null));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    private TableColumn<OpsRecord, String> col(String title, double width, Function<OpsRecord, String> value,
                                               String styleClass) {
        TableColumn<OpsRecord, String> c = new TableColumn<>(title);
        c.setPrefWidth(width);
        c.setSortable(false);
        c.setCellValueFactory(cd -> new ReadOnlyObjectWrapper<>(value.apply(cd.getValue())));
        if (styleClass != null) c.getStyleClass().add(styleClass);
        return c;
    }

    /** Deux informations empilées dans une cellule, pour garder un tableau lisible à côté du panneau de filtres. */
    private TableColumn<OpsRecord, OpsRecord> twoLine(String title, double width, Function<OpsRecord, String> main,
                                                      Function<OpsRecord, String> sub, String mainClass) {
        TableColumn<OpsRecord, OpsRecord> c = new TableColumn<>(title);
        c.setPrefWidth(width);
        c.setSortable(false);
        c.setCellValueFactory(cd -> new ReadOnlyObjectWrapper<>(cd.getValue()));
        c.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(OpsRecord r, boolean empty) {
                super.updateItem(r, empty);
                setText(null);
                setGraphic(empty || r == null ? null
                        : new VBox(0, Ui.label(main.apply(r), mainClass), Ui.label(sub.apply(r), "text-subtle")));
            }
        });
        return c;
    }

    private TableColumn<OpsRecord, OpsRecord> statusColumn() {
        TableColumn<OpsRecord, OpsRecord> c = new TableColumn<>("STATUT");
        c.setPrefWidth(118);
        c.setSortable(false);
        c.setCellValueFactory(cd -> new ReadOnlyObjectWrapper<>(cd.getValue()));
        c.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(OpsRecord r, boolean empty) {
                super.updateItem(r, empty);
                setText(null);
                setGraphic(empty || r == null ? null : Ui.statusBadge(r.status()));
            }
        });
        return c;
    }

    private void showDetails(OpsRecord r) {
        GridPane g = new GridPane();
        g.setHgap(18);
        g.setVgap(10);
        String[][] rows = {
                {"Date", Formats.date(r.createdAt())},
                {"Métier", r.trade()},
                {"Ville", r.city()},
                {"Client", r.client() + " (" + r.clientType().getLabel() + ")"},
                {"Urgence", r.urgency().getLabel()},
                {"Devis reçus", String.valueOf(r.quotes())},
                {"Délai 1re réponse", OpsFormat.hours(r.firstResponseHours())},
                {"Montant accepté", r.isWon() ? OpsFormat.mad(r.amount()) : "—"},
                {"Artisan", r.artisan() + (r.hasQuote() ? (r.artisanVerified() ? " · vérifié" : " · non vérifié") : "")},
                {"Note client", r.isRated() ? r.rating() + " / 5" : "Pas encore évaluée"}};
        for (int i = 0; i < rows.length; i++) {
            g.add(Ui.label(rows[i][0], "kv-key"), 0, i);
            g.add(Ui.label(rows[i][1], "kv-value"), 1, i);
        }
        HBox head = new HBox(10, Ui.statusBadge(r.status()));
        Button close = Ui.button("Fermer", "btn-secondary", null);
        Dialogs.Handle h = Dialogs.show(table, "Intervention " + r.reference(), new VBox(16, head, g), List.of(close));
        close.setOnAction(e -> h.close());
    }
}
