package ma.fixi.view.chart;

import java.util.List;
import java.util.function.DoubleFunction;
import javafx.scene.Group;
import javafx.scene.layout.Region;
import javafx.scene.shape.ArcTo;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.Line;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;

/**
 * Histogramme d'une seule série (une seule couleur pour toutes les barres).
 * Barres fines, extrémité arrondie de 4 px côté valeur et posée à plat sur la ligne de base,
 * 2 px d'écart minimum entre barres. Au survol : la barre est mise en avant et une infobulle s'affiche.
 * La dernière valeur est donnée en texte par la carte qui contient le graphique.
 */
public class BarChartView extends Region {

    private static final double LEFT = 52;
    private static final double BOTTOM = 28;
    private static final double TOP = 22;
    private static final double RIGHT = 12;

    private final Group plot = new Group();
    private final ChartSupport.Tip tip = new ChartSupport.Tip();

    private List<String> labels = List.of();
    private List<String> tooltips = List.of();
    private double[] values = new double[0];
    private String seriesName = "";
    private DoubleFunction<String> axisFormat = v -> String.valueOf((long) v);
    private DoubleFunction<String> valueFormat = v -> String.valueOf((long) v);

    public BarChartView() {
        getStyleClass().add("viz-chart");
        getChildren().addAll(plot, tip);
        setMinHeight(200);
        setPrefHeight(260);
    }

    public void setData(String seriesName, List<String> labels, List<String> tooltips, double[] values,
                        DoubleFunction<String> axisFormat, DoubleFunction<String> valueFormat) {
        this.seriesName = seriesName;
        this.labels = labels;
        this.tooltips = tooltips;
        this.values = values;
        this.axisFormat = axisFormat;
        this.valueFormat = valueFormat;
        dirty = true;
        requestLayout();
    }

    /** Taille et données du dernier rendu : on ne reconstruit que si l'une d'elles change. */
    private double builtW = -1;
    private double builtH = -1;
    private boolean dirty = true;

    @Override
    protected void layoutChildren() {
        if (!dirty && getWidth() == builtW && getHeight() == builtH) {
            return;
        }
        dirty = false;
        builtW = getWidth();
        builtH = getHeight();
        build();
        // Les nœuds créés pendant la mise en page doivent recevoir leur style tout de suite.
        plot.applyCss();
    }

    private void build() {
        plot.getChildren().clear();
        tip.setVisible(false);
        int n = values.length;
        double plotW = Math.max(10, getWidth() - LEFT - RIGHT);
        double plotH = Math.max(10, getHeight() - TOP - BOTTOM);
        if (n == 0) return;

        double dataMax = 0;
        for (double v : values) dataMax = Math.max(dataMax, v);
        ChartSupport.Ticks ticks = ChartSupport.ticks(dataMax, 4);
        double maxY = ticks.max();
        for (int i = 0; i <= ticks.count(); i++) {
            double v = i * ticks.step();
            double y = TOP + plotH - v / maxY * plotH;
            Line grid = new Line(LEFT, y, LEFT + plotW, y);
            grid.getStyleClass().add(i == 0 ? "viz-baseline" : "viz-grid");
            Text t = ChartSupport.text(axisFormat.apply(v), "viz-axis-label");
            t.setX(LEFT - 10 - t.getLayoutBounds().getWidth());
            t.setY(y + 4);
            plot.getChildren().addAll(grid, t);
        }

        double slot = plotW / n;
        double barW = Math.max(3, Math.min(34, slot * 0.6));
        barW = Math.min(barW, slot - 2);
        int every = Math.max(1, (int) Math.ceil(58 / slot));
        double base = TOP + plotH;
        for (int i = 0; i < n; i++) {
            final int index = i;
            double cx = LEFT + slot * i + slot / 2;
            double h = values[i] / maxY * plotH;
            Path bar = roundedTop(cx - barW / 2, base, barW, h, 4);
            bar.getStyleClass().addAll("viz-bar", "viz-fill-1");

            // Zone de survol : toute la colonne, plus grande que la barre.
            Rectangle hit = new Rectangle(LEFT + slot * i, TOP, slot, plotH);
            hit.setFill(javafx.scene.paint.Color.TRANSPARENT);
            hit.setOnMouseEntered(e -> {
                bar.getStyleClass().add("hover");
                tip.show(tooltips.get(index), List.of(ChartSupport.Tip.row(1, false, seriesName,
                        valueFormat.apply(values[index]))));
                tip.place(cx, base - h, getWidth(), getHeight());
            });
            hit.setOnMouseExited(e -> {
                bar.getStyleClass().remove("hover");
                tip.setVisible(false);
            });
            plot.getChildren().addAll(bar, hit);

            if (i % every == 0 || (i == n - 1 && every == 1)) {
                Text t = ChartSupport.text(labels.get(i), "viz-axis-label");
                t.setX(cx - t.getLayoutBounds().getWidth() / 2);
                t.setY(base + 20);
                t.setMouseTransparent(true);
                plot.getChildren().add(t);
            }
        }
        tip.toFront();
    }

    static Path roundedTop(double x, double base, double w, double h, double radius) {
        double r = Math.min(radius, Math.min(w / 2, h));
        double top = base - h;
        Path p = new Path();
        if (h <= 0) {
            return p;
        }
        p.getElements().addAll(
                new MoveTo(x, base),
                new LineTo(x, top + r),
                new ArcTo(r, r, 0, x + r, top, false, true),
                new LineTo(x + w - r, top),
                new ArcTo(r, r, 0, x + w, top + r, false, true),
                new LineTo(x + w, base),
                new ClosePath());
        return p;
    }
}
