package ma.fixi.view.operator;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import ma.fixi.view.Navigator;
import ma.fixi.view.chart.Sparkline;
import ma.fixi.view.component.Toast;
import ma.fixi.view.component.Ui;
import ma.fixi.view.operator.OpsAnalytics.Kpi;
import ma.fixi.view.operator.OpsExporter.Format;
import ma.fixi.view.operator.OpsExporter.Report;

/** Éléments d'interface partagés par les pages du portail opérateur. */
public final class OpsUi {

    /**
     * Dossier d'export imposé (outil de captures d'écran) : évite la fenêtre « Enregistrer sous ».
     * {@code null} en usage normal.
     */
    private static Path forcedExportDir;

    private OpsUi() {
    }

    public static void forceExportDir(Path dir) {
        forcedExportDir = dir;
    }

    /** Carte avec titre, sous-titre facultatif, actions à droite et contenu. */
    public static VBox card(String title, String subtitle, Node content, Node... actions) {
        Label t = Ui.label(title, "section-title");
        VBox titles = new VBox(3, t);
        if (subtitle != null) {
            Label s = Ui.label(subtitle, "text-subtle");
            s.setWrapText(true);
            titles.getChildren().add(s);
        }
        HBox head = new HBox(10, titles, Ui.hSpacer());
        head.getChildren().addAll(actions);
        head.setAlignment(Pos.TOP_LEFT);
        VBox card = new VBox(16, head, content);
        card.getStyleClass().add("card");
        card.setMinWidth(0);
        HBox.setHgrow(card, Priority.ALWAYS);
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    /** Tuile d'indicateur : libellé, valeur, variation colorée avec flèche, mini-courbe. */
    public static VBox kpiTile(Kpi k, String icon, String tone) {
        Label name = Ui.label(k.label(), "kpi-label");
        HBox head = new HBox(10, Ui.iconTile(icon, 34, tone), name);
        head.setAlignment(Pos.CENTER_LEFT);

        Label value = Ui.label(OpsFormat.value(k), "kpi-value");
        value.setMinWidth(Region.USE_PREF_SIZE);
        boolean flat = Math.abs(k.delta()) < 0.05;
        String deltaIcon = flat ? "fth-minus" : k.delta() > 0 ? "fth-arrow-up-right" : "fth-arrow-down-right";
        Label delta = new Label(OpsFormat.delta(k), Ui.icon(deltaIcon, 13));
        delta.setGraphicTextGap(3);
        delta.getStyleClass().addAll("kpi-delta", flat ? "kpi-delta-flat" : k.improving() ? "kpi-delta-good" : "kpi-delta-bad");
        delta.setMinWidth(Region.USE_PREF_SIZE);
        Label vs = Ui.label("vs " + OpsFormat.value(k.unit(), k.previous()), "text-subtle");
        vs.setMinWidth(Region.USE_PREF_SIZE);
        HBox deltaRow = new HBox(8, delta, vs);
        deltaRow.setAlignment(Pos.CENTER_LEFT);
        VBox left = new VBox(8, value, deltaRow);
        left.setMinWidth(Region.USE_PREF_SIZE);
        HBox.setHgrow(left, Priority.ALWAYS);

        Sparkline spark = new Sparkline(k.trend());
        HBox body = new HBox(10, left, spark);
        body.setAlignment(Pos.BOTTOM_LEFT);

        VBox tile = new VBox(14, head, body);
        tile.getStyleClass().addAll("card", "kpi-tile");
        tile.setMaxWidth(Double.MAX_VALUE);
        javafx.scene.control.Tooltip.install(tile, new javafx.scene.control.Tooltip(k.label() + " : "
                + OpsFormat.value(k) + " (période précédente : " + OpsFormat.value(k.unit(), k.previous()) + ")"));
        return tile;
    }

    /** Pastilles des critères actifs, chacune retirable, et « Tout effacer ». */
    public static void renderChips(FlowPane row, OpsFilter filter, Runnable onChange) {
        row.getChildren().clear();
        var chips = filter.chips();
        row.setVisible(!chips.isEmpty());
        row.setManaged(!chips.isEmpty());
        if (chips.isEmpty()) {
            return;
        }
        row.getChildren().add(Ui.label("Filtres actifs :", "text-subtle"));
        for (OpsFilter.Chip c : chips) {
            Button x = new Button();
            x.setGraphic(Ui.icon("fth-x", 13));
            x.getStyleClass().add("active-chip-remove");
            x.setOnAction(e -> {
                c.remove().run();
                onChange.run();
            });
            Label text = Ui.label(c.label(), "active-chip-text");
            HBox chip = new HBox(2, text, x);
            chip.setAlignment(Pos.CENTER_LEFT);
            chip.getStyleClass().add("active-chip");
            row.getChildren().add(chip);
        }
        Button clear = new Button("Tout effacer");
        clear.getStyleClass().add("link");
        clear.setOnAction(e -> {
            filter.clearCriteria();
            onChange.run();
        });
        row.getChildren().add(clear);
    }

    /** Menu « Exporter » : documents disponibles depuis la page courante. */
    public static MenuButton exportMenu(Node owner, Report... reports) {
        MenuButton menu = new MenuButton("Exporter", Ui.icon("fth-download", 15));
        menu.getStyleClass().addAll("btn-primary", "export-menu");
        menu.setMinWidth(Region.USE_PREF_SIZE);
        for (Report r : reports) {
            for (Format f : Format.values()) {
                MenuItem item = new MenuItem(r.getLabel() + " — " + f.getLabel(),
                        Ui.icon(f == Format.PDF ? "fth-file-text" : "fth-grid", 15));
                item.setOnAction(e -> export(owner, r, f, null));
                menu.getItems().add(item);
            }
        }
        return menu;
    }

    /**
     * Demande où enregistrer puis génère le document avec les filtres courants.
     * Affiche un message de confirmation et prévient {@code onDone} (historique).
     */
    public static void export(Node owner, Report report, Format format, Consumer<OpsState.ExportEntry> onDone) {
        String name = OpsExporter.defaultFileName(report, format);
        Path target;
        if (forcedExportDir != null) {
            try {
                java.nio.file.Files.createDirectories(forcedExportDir);
            } catch (IOException ex) {
                Toast.error(owner, "Dossier d'export inaccessible : " + ex.getMessage());
                return;
            }
            target = forcedExportDir.resolve(name);
        } else {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Enregistrer « " + report.getLabel() + " »");
            chooser.setInitialFileName(name);
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(format.getLabel(),
                    "*." + format.getExtension()));
            File home = new File(System.getProperty("user.home"), "Downloads");
            if (home.isDirectory()) chooser.setInitialDirectory(home);
            File file = chooser.showSaveDialog(Navigator.stage());
            if (file == null) {
                return;
            }
            target = file.toPath();
        }
        try {
            OpsState.ExportEntry entry = OpsExporter.export(report, format, OpsState.analytics(), OpsState.filter(),
                    target);
            Toast.success(owner, "« " + entry.fileName() + " » enregistré (" + OpsFormat.bytes(entry.bytes()) + ").");
            if (onDone != null) onDone.accept(entry);
        } catch (IOException | RuntimeException ex) {
            Toast.error(owner, "Export impossible : " + ex.getMessage());
        }
    }
}
