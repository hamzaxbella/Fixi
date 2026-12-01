package ma.fixi.controller;

import java.awt.Desktop;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import javafx.fxml.FXML;
import javafx.geometry.HPos;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import ma.fixi.view.Navigator;
import ma.fixi.view.Page;
import ma.fixi.view.Route;
import ma.fixi.view.component.Toast;
import ma.fixi.view.component.Ui;
import ma.fixi.view.operator.OpsAnalytics;
import ma.fixi.view.operator.OpsExporter;
import ma.fixi.view.operator.OpsExporter.Format;
import ma.fixi.view.operator.OpsExporter.Report;
import ma.fixi.view.operator.OpsFilter;
import ma.fixi.view.operator.OpsFormat;
import ma.fixi.view.operator.OpsState;
import ma.fixi.view.operator.OpsUi;

/**
 * Exports et rapports : périmètre (filtres courants), modèles de documents PDF / CSV
 * et historique des fichiers générés pendant la session.
 */
public class OpsExportsController implements Page {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.FRANCE);

    @FXML private VBox scopeBox;
    @FXML private GridPane reportGrid;
    @FXML private VBox historyBox;

    @FXML
    private void initialize() {
        for (int i = 0; i < 2; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(50);
            reportGrid.getColumnConstraints().add(cc);
        }
    }

    @Override
    public void onShow(Route route, Object param) {
        refresh();
    }

    private void refresh() {
        showScope();
        showReports();
        showHistory();
    }

    private void showScope() {
        OpsFilter f = OpsState.filter();
        OpsAnalytics a = OpsState.analytics();
        Label title = Ui.label("Périmètre des exports", "h3");
        Label hint = Ui.label("Les documents reprennent les filtres choisis dans la vue d'ensemble ou la page Interventions.",
                "text-subtle");
        hint.setWrapText(true);
        VBox titles = new VBox(3, title, hint);
        HBox.setHgrow(titles, Priority.ALWAYS);
        Button edit = Ui.button("Modifier les filtres", "btn-ghost", "fth-sliders");
        edit.getStyleClass().add("btn-small");
        edit.setOnAction(e -> Navigator.goTo(Route.OPS_ACTIVITY));
        HBox head = new HBox(12, titles, edit);
        head.setAlignment(Pos.TOP_LEFT);

        FlowPane facts = new FlowPane(10, 10);
        facts.getChildren().add(fact("fth-calendar", "Période : " + f.getPeriod().getLabel().toLowerCase(Locale.FRANCE)
                + " (" + f.periodLabel(OpsState.today()) + ")"));
        facts.getChildren().add(fact("fth-list", OpsFormat.count(a.records().size()) + " interventions"));
        facts.getChildren().add(fact("fth-trending-up", OpsFormat.madCompact(a.kpis().get(1).value()) + " de volume d'affaires"));
        List<OpsFilter.Chip> chips = f.chips();
        facts.getChildren().add(fact("fth-filter", chips.isEmpty() ? "Aucun filtre"
                : chips.stream().map(OpsFilter.Chip::label).reduce((x, y) -> x + ", " + y).orElse("")));

        VBox card = new VBox(14, head, facts);
        card.getStyleClass().addAll("card", "scope-card");
        scopeBox.getChildren().setAll(card);
    }

    private Label fact(String icon, String text) {
        Label l = new Label(text, Ui.icon(icon, 14, "icon-primary"));
        l.setGraphicTextGap(7);
        l.getStyleClass().add("scope-fact");
        l.setWrapText(true);
        return l;
    }

    private void showReports() {
        reportGrid.getChildren().clear();
        Report[] reports = Report.values();
        String[] tones = {"tile-lilac", "tile-blue", "tile-green", "tile-amber"};
        for (int i = 0; i < reports.length; i++) {
            reportGrid.add(reportCard(reports[i], tones[i]), i % 2, i / 2);
        }
    }

    private VBox reportCard(Report r, String tone) {
        Label title = Ui.label(r.getLabel(), "h3");
        Label desc = Ui.label(r.getDescription(), "text-muted");
        desc.setWrapText(true);
        VBox text = new VBox(4, title, desc);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox head = new HBox(14, Ui.iconTile(r.getIcon(), 44, tone), text);
        head.setAlignment(Pos.TOP_LEFT);

        HBox seg = new HBox();
        seg.getStyleClass().add("segmented");
        ToggleGroup group = new ToggleGroup();
        for (Format f : Format.values()) {
            ToggleButton t = new ToggleButton(f == Format.PDF ? "PDF" : "CSV (Excel)",
                    Ui.icon(f == Format.PDF ? "fth-file-text" : "fth-grid", 14));
            t.setUserData(f);
            t.setToggleGroup(group);
            t.setSelected(f == Format.PDF);
            t.setOnAction(e -> {
                if (!t.isSelected()) t.setSelected(true);
            });
            seg.getChildren().add(t);
        }
        Button generate = Ui.button("Générer", "btn-primary", "fth-download");
        generate.setOnAction(e -> OpsUi.export(generate, r, (Format) group.getSelectedToggle().getUserData(),
                entry -> showHistory()));
        String note = r == Report.INTERVENTIONS ? "PDF : " + OpsExporter.PDF_MAX_ROWS + " lignes max. · CSV : tout"
                : "A4 portrait · CSV séparé par « ; »";
        Label noteLabel = Ui.label(note, "text-subtle");
        HBox actions = new HBox(10, seg, Ui.hSpacer(), generate);
        actions.setAlignment(Pos.CENTER_LEFT);
        VBox card = new VBox(16, head, noteLabel, actions);
        card.getStyleClass().addAll("card", "report-card");
        card.setMaxWidth(Double.MAX_VALUE);
        card.setMaxHeight(Double.MAX_VALUE);
        GridPane.setHalignment(card, HPos.LEFT);
        return card;
    }

    private void showHistory() {
        List<OpsState.ExportEntry> entries = OpsState.exports();
        Label title = Ui.label("Historique des exports", "section-title");
        Label hint = Ui.label("Documents générés pendant cette session.", "text-subtle");
        VBox card = new VBox(14, new VBox(3, title, hint));
        card.getStyleClass().add("card");
        if (entries.isEmpty()) {
            card.getChildren().add(Ui.emptyState("fth-download", "Aucun export pour l'instant",
                    "Choisissez un modèle ci-dessus puis « Générer ». Le fichier apparaîtra ici.", null));
        } else {
            GridPane g = new GridPane();
            g.getStyleClass().add("ops-table");
            String[] heads = {"FICHIER", "DOCUMENT", "FORMAT", "LIGNES", "TAILLE", "CRÉÉ LE", ""};
            // Colonnes de largeur fixe ; seule la colonne « Fichier » s'étire (nom tronqué si besoin).
            double[] widths = {0, 190, 80, 70, 80, 150, 104};
            for (int i = 0; i < heads.length; i++) {
                ColumnConstraints cc = new ColumnConstraints();
                if (i == 0) {
                    cc.setHgrow(Priority.ALWAYS);
                    cc.setMinWidth(120);
                } else {
                    cc.setPrefWidth(widths[i]);
                    cc.setMinWidth(widths[i]);
                }
                g.getColumnConstraints().add(cc);
                Label h = Ui.label(heads[i], "ops-th");
                h.setMaxWidth(Double.MAX_VALUE);
                g.add(h, i, 0);
            }
            int row = 1;
            for (OpsState.ExportEntry e : entries) {
                Label file = new Label(e.fileName(), Ui.icon(e.format().equals("PDF") ? "fth-file-text" : "fth-grid", 15,
                        "icon-primary"));
                file.setGraphicTextGap(8);
                file.getStyleClass().add("semibold");
                Button open = Ui.button("Ouvrir", "btn-ghost", "fth-external-link");
                open.getStyleClass().add("btn-small");
                open.setOnAction(ev -> open(e));
                javafx.scene.Node[] cells = {file, Ui.label(e.report(), "ops-td"),
                        Ui.badge(e.format(), e.format().equals("PDF") ? "badge-primary" : "badge-info"),
                        Ui.label(OpsFormat.count(e.rows()), "ops-td"), Ui.label(OpsFormat.bytes(e.bytes()), "ops-td"),
                        Ui.label(WHEN.format(e.createdAt()), "ops-td"), open};
                for (int c = 0; c < cells.length; c++) {
                    // Chaque cellule occupe toute sa colonne : la ligne de séparation est continue.
                    HBox cell = new HBox(cells[c]);
                    cell.setMinWidth(0);
                    cell.setAlignment(Pos.CENTER_LEFT);
                    cell.getStyleClass().add("ops-cell");
                    cell.setMaxWidth(Double.MAX_VALUE);
                    if (cells[c] instanceof Label l) {
                        l.getStyleClass().remove("ops-td");
                        l.setMinWidth(0);
                    }
                    g.add(cell, c, row);
                }
                row++;
            }
            card.getChildren().add(g);
        }
        historyBox.getChildren().setAll(card);
    }

    /** Ouvre le fichier avec l'application par défaut (hors du thread JavaFX pour ne pas le bloquer). */
    private void open(OpsState.ExportEntry e) {
        Thread t = new Thread(() -> {
            try {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(e.path().toFile());
                }
            } catch (Exception ex) {
                javafx.application.Platform.runLater(() ->
                        Toast.error(historyBox, "Impossible d'ouvrir le fichier : " + ex.getMessage()));
            }
        }, "fixi-open-export");
        t.setDaemon(true);
        t.start();
    }
}
