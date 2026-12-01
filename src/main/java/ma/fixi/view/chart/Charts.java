package ma.fixi.view.chart;

import java.util.List;
import java.util.function.DoubleFunction;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import ma.fixi.view.operator.OpsAnalytics.Slice;
import ma.fixi.view.operator.OpsFormat;

/** Graphiques construits avec des nœuds simples : barres classées, barre segmentée, entonnoir. */
public final class Charts {

    private Charts() {
    }

    /**
     * Barres horizontales classées (une seule couleur : les catégories n'ont pas d'ordre).
     * Chaque ligne porte son nom et sa valeur en texte : l'identité ne dépend jamais de la couleur.
     */
    public static VBox rankedBars(List<Slice> slices, DoubleFunction<String> format) {
        VBox box = new VBox(10);
        double max = slices.stream().mapToDouble(Slice::value).max().orElse(1);
        double total = slices.stream().mapToDouble(Slice::value).sum();
        for (Slice s : slices) {
            Label name = new Label(s.label());
            name.getStyleClass().add("viz-row-label");
            name.setMinWidth(104);
            name.setPrefWidth(104);
            StackPane track = barTrack(max == 0 ? 0 : s.value() / max, "viz-bg-1");
            HBox.setHgrow(track, Priority.ALWAYS);
            Label value = new Label(format.apply(s.value()));
            value.getStyleClass().add("viz-row-value");
            value.setMinWidth(Region.USE_PREF_SIZE);
            Label share = new Label(total == 0 ? "" : OpsFormat.percent(s.value() / total * 100));
            share.getStyleClass().add("viz-row-share");
            share.setMinWidth(52);
            share.setAlignment(Pos.CENTER_RIGHT);
            HBox row = new HBox(12, name, track, value, share);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("viz-hover-row");
            install(row, s.label() + " : " + format.apply(s.value()));
            box.getChildren().add(row);
        }
        return box;
    }

    private static StackPane barTrack(double fraction, String colorClass) {
        Region fill = new Region();
        fill.getStyleClass().addAll("viz-hbar", colorClass);
        fill.setMinWidth(0);
        StackPane track = new StackPane(fill);
        track.setAlignment(Pos.CENTER_LEFT);
        track.setMinWidth(60);
        track.setMinHeight(12);
        fill.maxWidthProperty().bind(track.widthProperty().multiply(Math.max(0.004, fraction)));
        fill.setPrefHeight(12);
        fill.setMaxHeight(12);
        return track;
    }

    /**
     * Partie d'un tout (au plus 5 segments) : une barre segmentée avec 2 px d'écart,
     * suivie d'une légende chiffrée (nom, nombre, part).
     */
    public static VBox segmentedBar(List<Slice> slices) {
        double total = slices.stream().mapToDouble(Slice::value).sum();
        HBox bar = new HBox(2);
        bar.getStyleClass().add("viz-segmented");
        bar.setMinHeight(16);
        bar.setPrefHeight(16);
        VBox legend = new VBox(10);
        for (int i = 0; i < slices.size(); i++) {
            Slice s = slices.get(i);
            int slot = i + 1;
            double frac = total == 0 ? 0 : s.value() / total;
            String share = OpsFormat.percent(frac * 100);
            if (s.value() > 0) {
                Region seg = new Region();
                seg.getStyleClass().addAll("viz-segment", "viz-bg-" + slot);
                seg.setMinWidth(3);
                seg.prefWidthProperty().bind(bar.widthProperty().subtract(2 * (slices.size() - 1)).multiply(frac));
                install(seg, s.label() + " : " + OpsFormat.count(s.value()) + " (" + share + ")");
                bar.getChildren().add(seg);
            }
            Label name = new Label(s.label(), ChartSupport.swatch(slot, false));
            name.setGraphicTextGap(9);
            name.getStyleClass().add("viz-row-label");
            name.setMinWidth(Region.USE_PREF_SIZE);
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            Label count = new Label(OpsFormat.count(s.value()));
            count.getStyleClass().add("viz-row-value");
            count.setMinWidth(Region.USE_PREF_SIZE);
            Label pct = new Label(share);
            pct.getStyleClass().add("viz-row-share");
            pct.setMinWidth(52);
            pct.setAlignment(Pos.CENTER_RIGHT);
            HBox row = new HBox(10, name, spacer, count, pct);
            row.setAlignment(Pos.CENTER_LEFT);
            legend.getChildren().add(row);
        }
        VBox box = new VBox(20, bar, legend);
        return box;
    }

    /**
     * Entonnoir de conversion : étapes ordonnées, donc rampe violette du plus foncé (première étape)
     * au plus clair. Chaque étape indique sa part par rapport à l'étape précédente.
     */
    public static VBox funnel(List<Slice> steps) {
        VBox box = new VBox(12);
        double first = steps.isEmpty() ? 1 : Math.max(1, steps.get(0).value());
        for (int i = 0; i < steps.size(); i++) {
            Slice s = steps.get(i);
            int ramp = steps.size() - i; // 5 = le plus foncé
            Label name = new Label(s.label());
            name.getStyleClass().add("viz-row-label");
            Label value = new Label(OpsFormat.count(s.value()));
            value.getStyleClass().add("viz-row-value");
            String conv = i == 0 ? "100 %" : OpsFormat.percent(steps.get(i - 1).value() == 0 ? 0
                    : s.value() / steps.get(i - 1).value() * 100) + " de l'étape préc.";
            Label rate = new Label(conv);
            rate.getStyleClass().add("viz-row-share");
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            HBox head = new HBox(8, name, spacer, value, rate);
            head.setAlignment(Pos.BASELINE_LEFT);
            StackPane track = barTrack(s.value() / first, "viz-ord-" + Math.max(1, Math.min(5, ramp)));
            track.getStyleClass().add("viz-funnel-track");
            VBox step = new VBox(6, head, track);
            install(step, s.label() + " : " + OpsFormat.count(s.value()) + " · " + conv);
            box.getChildren().add(step);
        }
        return box;
    }

    private static void install(javafx.scene.Node node, String text) {
        Tooltip t = new Tooltip(text);
        t.setShowDelay(Duration.millis(120));
        Tooltip.install(node, t);
    }
}
