package ma.fixi.view.chart;

import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;

/**
 * Outils communs aux graphiques : graduations « rondes », textes d'axe et infobulle.
 *
 * <p>Couleurs : les séries utilisent les classes {@code viz-*-1…5} de {@code fixi.css}
 * (violet Fixi, orange, turquoise, jaune, rose), dans cet ordre fixe et jamais recyclées.
 * Palette validée (contraste et daltonisme) avec l'outil de la compétence « dataviz ».</p>
 */
public final class ChartSupport {

    private ChartSupport() {
    }

    /** Graduations : maximum arrondi et pas, pour environ {@code count} intervalles. */
    public record Ticks(double max, double step) {
        public int count() {
            return (int) Math.round(max / step);
        }
    }

    public static Ticks ticks(double dataMax, int count) {
        if (dataMax <= 0) {
            return new Ticks(count, 1);
        }
        double raw = dataMax / count;
        double mag = Math.pow(10, Math.floor(Math.log10(raw)));
        double norm = raw / mag;
        double step = (norm <= 1 ? 1 : norm <= 2 ? 2 : norm <= 2.5 ? 2.5 : norm <= 5 ? 5 : 10) * mag;
        double max = Math.ceil(dataMax / step) * step;
        if (max <= dataMax * 1.0001 && max - dataMax < step * 0.08) {
            max += step; // laisser un peu d'air au-dessus du point le plus haut
        }
        return new Ticks(max, step);
    }

    public static Text text(String value, String styleClass) {
        Text t = new Text(value);
        t.getStyleClass().add(styleClass);
        return t;
    }

    /** Pastille de couleur d'une série (légende, infobulle). */
    public static Region swatch(int slot, boolean line) {
        Region r = new Region();
        r.getStyleClass().addAll(line ? "viz-swatch-line" : "viz-swatch", "viz-bg-" + slot);
        r.setMinSize(line ? 14 : 10, line ? 3 : 10);
        r.setMaxSize(line ? 14 : 10, line ? 3 : 10);
        return r;
    }

    /** Légende horizontale : une entrée par série, dans l'ordre des couleurs. */
    public static HBox legend(List<String> names, boolean line) {
        HBox box = new HBox(16);
        box.setAlignment(Pos.CENTER_LEFT);
        for (int i = 0; i < names.size(); i++) {
            Label l = new Label(names.get(i), swatch(i + 1, line));
            l.setGraphicTextGap(7);
            l.getStyleClass().add("viz-legend");
            box.getChildren().add(l);
        }
        return box;
    }

    /** Infobulle des graphiques : titre puis lignes « pastille · nom · valeur ». */
    public static final class Tip extends VBox {
        public Tip() {
            super(6);
            getStyleClass().add("viz-tooltip");
            setManaged(false);
            setVisible(false);
            setMouseTransparent(true);
        }

        public void show(String title, List<Node> rows) {
            getChildren().setAll(new Label(title));
            getChildren().get(0).getStyleClass().add("viz-tooltip-title");
            getChildren().addAll(rows);
            setVisible(true);
            applyCss();
            autosize();
        }

        public static HBox row(int slot, boolean line, String name, String value) {
            Label n = new Label(name);
            n.getStyleClass().add("viz-tooltip-name");
            Region spacer = new Region();
            HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
            Label v = new Label(value);
            v.getStyleClass().add("viz-tooltip-value");
            HBox row = slot > 0 ? new HBox(8, swatch(slot, line), n, spacer, v) : new HBox(8, n, spacer, v);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setMinWidth(170);
            return row;
        }

        /** Place l'infobulle à côté du point (x, y), en restant dans le graphique. */
        public void place(double x, double y, double width, double height) {
            double w = prefWidth(-1);
            double h = prefHeight(-1);
            double left = x + 14;
            if (left + w > width) {
                left = x - 14 - w;
            }
            double top = Math.max(0, Math.min(y - h / 2, height - h));
            resizeRelocate(Math.max(0, left), top, w, h);
            toFront();
        }
    }
}
