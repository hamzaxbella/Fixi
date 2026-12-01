package ma.fixi.view.chart;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import javafx.scene.shape.Circle;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.Line;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;

/**
 * Courbes sur un seul axe vertical (jamais deux échelles), avec :
 * grille discrète, aire légère sous la première série, étiquettes directes en bout de courbe,
 * et au survol un réticule vertical + une infobulle donnant toutes les séries.
 */
public class LineChartView extends Region {

    /** Une série ; {@code slot} est sa couleur fixe (1 = violet Fixi). */
    public record Series(String name, String shortName, double[] values, int slot) {
    }

    private static final double LEFT = 52;
    private static final double BOTTOM = 28;
    private static final double TOP = 10;
    private static final double RIGHT = 86;

    private final Group plot = new Group();
    private final Group hover = new Group();
    private final ChartSupport.Tip tip = new ChartSupport.Tip();
    private final Rectangle hitArea = new Rectangle();

    private List<String> labels = List.of();
    private List<String> tooltips = List.of();
    private List<Series> series = List.of();
    private DoubleFunction<String> axisFormat = v -> String.valueOf((long) v);
    private DoubleFunction<String> valueFormat = v -> String.valueOf((long) v);

    private double plotW;
    private double plotH;
    private double maxY;

    public LineChartView() {
        getStyleClass().add("viz-chart");
        hitArea.setFill(javafx.scene.paint.Color.TRANSPARENT);
        hitArea.setOnMouseMoved(e -> showHover(e.getX()));
        hitArea.setOnMouseExited(e -> hideHover());
        hover.setMouseTransparent(true);
        getChildren().addAll(plot, hover, hitArea, tip);
        setMinHeight(200);
        setPrefHeight(260);
    }

    public void setData(List<String> labels, List<String> tooltips, List<Series> series,
                        DoubleFunction<String> axisFormat, DoubleFunction<String> valueFormat) {
        this.labels = labels;
        this.tooltips = tooltips;
        this.series = series;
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
        hideHover();
        double w = getWidth();
        double h = getHeight();
        plotW = Math.max(10, w - LEFT - RIGHT);
        plotH = Math.max(10, h - TOP - BOTTOM);
        hitArea.setX(LEFT);
        hitArea.setY(TOP);
        hitArea.setWidth(plotW);
        hitArea.setHeight(plotH);
        int n = labels.size();
        if (n == 0 || series.isEmpty()) {
            return;
        }

        double dataMax = 0;
        for (Series s : series) for (double v : s.values()) dataMax = Math.max(dataMax, v);
        ChartSupport.Ticks ticks = ChartSupport.ticks(dataMax, 4);
        maxY = ticks.max();

        for (int i = 0; i <= ticks.count(); i++) {
            double v = i * ticks.step();
            double y = y(v);
            Line grid = new Line(LEFT, y, LEFT + plotW, y);
            grid.getStyleClass().add(i == 0 ? "viz-baseline" : "viz-grid");
            Text t = ChartSupport.text(axisFormat.apply(v), "viz-axis-label");
            t.setX(LEFT - 10 - t.getLayoutBounds().getWidth());
            t.setY(y + 4);
            plot.getChildren().addAll(grid, t);
        }

        // Étiquettes de l'axe X espacées d'au moins 64 px.
        int every = Math.max(1, (int) Math.ceil(64 / Math.max(1, stepX(n))));
        for (int i = 0; i < n; i += every) {
            Text t = ChartSupport.text(labels.get(i), "viz-axis-label");
            double tw = t.getLayoutBounds().getWidth();
            t.setX(Math.max(LEFT - 6, Math.min(x(i, n) - tw / 2, LEFT + plotW + 10 - tw)));
            t.setY(TOP + plotH + 20);
            plot.getChildren().add(t);
        }

        // Aire légère sous la première série, puis les courbes (2 px).
        Series first = series.get(0);
        Path area = new Path();
        area.getStyleClass().addAll("viz-area", "viz-area-" + first.slot());
        area.getElements().add(new MoveTo(x(0, n), y(0)));
        for (int i = 0; i < n; i++) area.getElements().add(new LineTo(x(i, n), y(first.values()[i])));
        area.getElements().addAll(new LineTo(x(n - 1, n), y(0)), new ClosePath());
        plot.getChildren().add(area);

        List<double[]> endLabels = new ArrayList<>();
        for (Series s : series) {
            Path line = new Path();
            line.getStyleClass().addAll("viz-line", "viz-stroke-" + s.slot());
            for (int i = 0; i < n; i++) {
                double px = x(i, n);
                double py = y(s.values()[i]);
                line.getElements().add(i == 0 ? new MoveTo(px, py) : new LineTo(px, py));
            }
            plot.getChildren().add(line);
            Circle end = marker(s.slot(), x(n - 1, n), y(s.values()[n - 1]));
            plot.getChildren().add(end);
            endLabels.add(new double[]{y(s.values()[n - 1]), series.indexOf(s)});
        }

        // Étiquettes directes en bout de courbe, écartées si elles se chevauchent.
        endLabels.sort((a, b) -> Double.compare(a[0], b[0]));
        double lastY = -100;
        for (double[] e : endLabels) {
            Series s = series.get((int) e[1]);
            double ly = Math.max(e[0] + 4, lastY + 15);
            Text t = ChartSupport.text(s.shortName(), "viz-direct-label");
            t.setX(LEFT + plotW + 10);
            t.setY(ly);
            plot.getChildren().add(t);
            lastY = ly;
        }
        tip.toFront();
    }

    private Circle marker(int slot, double cx, double cy) {
        Circle c = new Circle(cx, cy, 4.5);
        c.getStyleClass().addAll("viz-marker", "viz-fill-" + slot);
        return c;
    }

    private double stepX(int n) {
        return n <= 1 ? plotW : plotW / (n - 1);
    }

    private double x(int i, int n) {
        return n <= 1 ? LEFT + plotW / 2 : LEFT + i * stepX(n);
    }

    private double y(double v) {
        return TOP + plotH - (maxY == 0 ? 0 : v / maxY * plotH);
    }

    private void showHover(double mouseX) {
        int n = labels.size();
        if (n == 0) return;
        int i = (int) Math.round((mouseX - LEFT) / stepX(n));
        i = Math.max(0, Math.min(n - 1, i));
        double px = x(i, n);
        hover.getChildren().clear();
        Line cross = new Line(px, TOP, px, TOP + plotH);
        cross.getStyleClass().add("viz-crosshair");
        hover.getChildren().add(cross);
        List<Node> rows = new ArrayList<>();
        double topY = TOP + plotH;
        for (Series s : series) {
            double py = y(s.values()[i]);
            topY = Math.min(topY, py);
            hover.getChildren().add(marker(s.slot(), px, py));
            rows.add(ChartSupport.Tip.row(s.slot(), true, s.name(), valueFormat.apply(s.values()[i])));
        }
        hover.applyCss();
        tip.show(tooltips.get(i), rows);
        tip.place(px, topY, getWidth(), getHeight());
    }

    /** Affiche le survol sur le point {@code index} (démonstrations et captures d'écran). */
    public void previewHover(int index) {
        int n = labels.size();
        if (n == 0) return;
        int i = Math.max(0, Math.min(n - 1, index));
        showHover(x(i, n));
    }

    private void hideHover() {
        hover.getChildren().clear();
        tip.setVisible(false);
    }
}
