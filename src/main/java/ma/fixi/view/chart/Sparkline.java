package ma.fixi.view.chart;

import javafx.scene.layout.Region;
import javafx.scene.shape.Circle;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;

/** Mini-courbe de tendance d'un indicateur (sans axes), avec un point sur la dernière valeur. */
public class Sparkline extends Region {

    private double[] values = new double[0];

    public Sparkline(double[] values) {
        this.values = values;
        getStyleClass().add("viz-sparkline");
        setMinSize(60, 28);
        setPrefSize(110, 36);
        setMaxHeight(36);
        setMouseTransparent(true);
    }

    @Override
    protected void layoutChildren() {
        getChildren().clear();
        int n = values.length;
        if (n < 2) return;
        double w = getWidth() - 6;
        double h = getHeight() - 6;
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (double v : values) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        double range = max - min == 0 ? 1 : max - min;
        Path line = new Path();
        Path area = new Path();
        line.getStyleClass().addAll("viz-line-thin", "viz-stroke-1");
        area.getStyleClass().addAll("viz-area", "viz-area-1");
        double lastX = 0;
        double lastY = 0;
        for (int i = 0; i < n; i++) {
            double x = 3 + i * w / (n - 1);
            double y = 3 + h - (values[i] - min) / range * h;
            line.getElements().add(i == 0 ? new MoveTo(x, y) : new LineTo(x, y));
            if (i == 0) area.getElements().add(new MoveTo(x, 3 + h));
            area.getElements().add(new LineTo(x, y));
            lastX = x;
            lastY = y;
        }
        area.getElements().addAll(new LineTo(lastX, 3 + h), new ClosePath());
        Circle dot = new Circle(lastX, lastY, 3);
        dot.getStyleClass().addAll("viz-marker-small", "viz-fill-1");
        getChildren().addAll(area, line, dot);
    }
}
