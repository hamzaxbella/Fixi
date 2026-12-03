package ma.fixi.dev;

import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.effect.DropShadow;
import javafx.scene.effect.Effect;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelReader;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.Border;
import javafx.scene.layout.BorderStroke;
import javafx.scene.layout.BorderStrokeStyle;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Paint;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.ArcTo;
import javafx.scene.shape.Circle;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.CubicCurveTo;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.HLineTo;
import javafx.scene.shape.Line;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.PathElement;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.QuadCurveTo;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.Shape;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.shape.VLineTo;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.transform.Transform;

/**
 * Outil de développement : convertit le graphe de scène JavaFX affiché en SVG vectoriel (rectangles,
 * bordures, textes éditables, tracés, images), pour l'importer dans Figma sous forme de calques modifiables.
 *
 * <p>Tout est exprimé en coordonnées de scène (1 px JavaFX = 1 px SVG). Les icônes Feather (police d'icônes)
 * sont converties en tracés vectoriels ; les textes en Plus Jakarta Sans restent des textes.</p>
 */
public final class SvgExporter {

    private static final String TEXT_FAMILY = "Plus Jakarta Sans";
    private static final Map<String, java.awt.Font> AWT_FONTS = new HashMap<>();

    private final StringBuilder defs = new StringBuilder();
    private final Map<Image, String> imageData = new IdentityHashMap<>();
    private int ids;

    private SvgExporter() {
    }

    /** SVG complet de la scène. */
    public static String export(Scene scene) {
        SvgExporter ex = new SvgExporter();
        double w = scene.getWidth();
        double h = scene.getHeight();
        StringBuilder body = new StringBuilder();
        Paint sceneFill = scene.getFill();
        if (sceneFill != null && !(sceneFill instanceof Color c && c.getOpacity() == 0)) {
            body.append("<rect id=\"scene\" x=\"0\" y=\"0\" width=\"").append(n(w)).append("\" height=\"").append(n(h))
                    .append('"').append(ex.paintAttr("fill", sceneFill, 0, 0, w, h)).append("/>\n");
        }
        ex.node(scene.getRoot(), body, new double[]{0, 0, w, h});
        StringBuilder out = new StringBuilder();
        out.append("<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\"")
                .append(n(w)).append("\" height=\"").append(n(h)).append("\" viewBox=\"0 0 ").append(n(w)).append(' ')
                .append(n(h)).append("\" fill=\"none\">\n");
        if (!ex.defs.isEmpty()) {
            out.append("<defs>\n").append(ex.defs).append("</defs>\n");
        }
        out.append(body).append("</svg>\n");
        return out.toString();
    }

    // ------------------------------------------------------------------ parcours

    private void node(Node node, StringBuilder out, double[] clip) {
        if (!node.isVisible() || node.getOpacity() <= 0.001) {
            return;
        }
        Bounds sb = node.localToScene(node.getBoundsInLocal());
        double[] myClip = clip;
        String clipRef = null;
        if (node.getClip() != null) {
            Node c = node.getClip();
            Bounds cb = node.localToScene(c.getBoundsInParent());
            myClip = intersect(clip, new double[]{cb.getMinX(), cb.getMinY(), cb.getMaxX(), cb.getMaxY()});
            clipRef = clipPath(node, c);
        }
        if (myClip == null || !intersects(myClip, sb)) {
            return;
        }

        StringBuilder inner = new StringBuilder();
        Transform t = node.getLocalToSceneTransform();
        if (node instanceof Region r) {
            region(r, t, inner);
        } else if (node instanceof Text text) {
            text(text, t, inner);
        } else if (node instanceof Shape s) {
            shape(s, t, inner);
        } else if (node instanceof ImageView iv) {
            image(iv, t, inner);
        }
        if (node instanceof Parent p) {
            for (Node child : p.getChildrenUnmodifiable()) {
                node(child, inner, myClip);
            }
        }
        if (inner.isEmpty()) {
            return;
        }
        String filter = effect(node.getEffect(), sb);
        boolean wrap = node instanceof Parent || node.getOpacity() < 1 || clipRef != null || filter != null;
        if (!wrap) {
            out.append(inner);
            return;
        }
        String gname = layerName(node);
        if (node instanceof Region r) {
            Transform rt = node.getLocalToSceneTransform();
            gname += " ⟦R=" + n(rt.getTx()) + "," + n(rt.getTy()) + "," + n(r.getWidth()) + "," + n(r.getHeight())
                    + shadowMeta(node.getEffect()) + "⟧";
        }
        out.append("<g id=\"").append(esc(gname)).append('"');
        if (node.getOpacity() < 1) {
            out.append(" opacity=\"").append(n(node.getOpacity())).append('"');
        }
        if (clipRef != null) {
            out.append(" clip-path=\"url(#").append(clipRef).append(")\"");
        }
        if (filter != null) {
            out.append(" filter=\"url(#").append(filter).append(")\"");
        }
        out.append(">\n").append(inner).append("</g>\n");
    }

    private static String shadowMeta(Effect e) {
        if (!(e instanceof DropShadow ds)) {
            return "";
        }
        Color c = ds.getColor();
        return ";S=" + n(ds.getOffsetX()) + "," + n(ds.getOffsetY()) + "," + n(ds.getRadius()) + "," + hex(c).substring(1)
                + "," + n(c.getOpacity()) + "," + n(ds.getSpread());
    }

    /** Géométrie d'un rectangle (coordonnées de scène) pour la passe Figma : x,y,l,h,rayons hg,hd,bd,bg. */
    private static String rectMeta(String kind, double x, double y, double w, double h, double[] r) {
        return " ⟦" + kind + "=" + n(x) + "," + n(y) + "," + n(w) + "," + n(h) + "," + n(Math.max(r[0], r[1])) + ","
                + n(Math.max(r[2], r[3])) + "," + n(Math.max(r[4], r[5])) + "," + n(Math.max(r[6], r[7]));
    }

    private static String layerName(Node node) {
        if (node instanceof Text t) {
            String s = t.getText() == null ? "" : t.getText().strip();
            return s.length() > 40 ? s.substring(0, 40) : s.isEmpty() ? "text" : s;
        }
        List<String> classes = new ArrayList<>(node.getStyleClass());
        if (node.getId() != null) {
            classes.add(0, node.getId());
        }
        if (classes.isEmpty()) {
            return node.getClass().getSimpleName();
        }
        return String.join(" ", classes);
    }

    // ------------------------------------------------------------------ régions

    private void region(Region r, Transform t, StringBuilder out) {
        double w = r.getWidth();
        double h = r.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        String tf = tf(t);
        double ox = tf == null ? t.getTx() : 0;
        double oy = tf == null ? t.getTy() : 0;
        Background bg = r.getBackground();
        if (r.getShape() != null) {
            regionShape(r, w, h, ox, oy, tf, out);
            return;
        }
        if (bg != null) {
            for (BackgroundFill f : bg.getFills()) {
                if (isClear(f.getFill())) {
                    continue;
                }
                Insets in = f.getInsets();
                double x = in.getLeft();
                double y = in.getTop();
                double fw = w - in.getLeft() - in.getRight();
                double fh = h - in.getTop() - in.getBottom();
                if (fw <= 0 || fh <= 0) {
                    continue;
                }
                double[] rad = radii(f.getRadii(), fw, fh);
                String meta = tf == null ? rectMeta("F", ox + x, oy + y, fw, fh, rad) + "⟧" : "";
                out.append(roundRect("fill" + meta, ox + x, oy + y, fw, fh, rad, tf))
                        .append(paintAttr("fill", f.getFill(), ox + x, oy + y, fw, fh)).append("/>\n");
            }
        }
        Border border = r.getBorder();
        if (border != null) {
            for (BorderStroke s : border.getStrokes()) {
                borderStroke(s, w, h, ox, oy, tf, out);
            }
        }
    }

    /** Région dessinée selon une forme CSS (-fx-shape : flèches de liste, icône calendrier…). */
    private void regionShape(Region r, double w, double h, double ox, double oy, String tf, StringBuilder out) {
        Shape shape = r.getShape();
        String d = shape instanceof SVGPath sp ? sp.getContent()
                : shape instanceof Path p ? pathData(p.getElements(), 0, 0) : null;
        Bounds sb = shape.getLayoutBounds();
        if (d == null || d.isBlank() || sb.getWidth() <= 0 || sb.getHeight() <= 0 || r.getBackground() == null) {
            return;
        }
        for (BackgroundFill f : r.getBackground().getFills()) {
            if (isClear(f.getFill())) {
                continue;
            }
            Insets in = f.getInsets();
            double fw = w - in.getLeft() - in.getRight();
            double fh = h - in.getTop() - in.getBottom();
            if (fw <= 0 || fh <= 0) {
                continue;
            }
            double sx = 1;
            double sy = 1;
            double tx;
            double ty;
            if (r.isScaleShape()) {
                sx = fw / sb.getWidth();
                sy = fh / sb.getHeight();
                tx = ox + in.getLeft() - sb.getMinX() * sx;
                ty = oy + in.getTop() - sb.getMinY() * sy;
            } else if (r.isCenterShape()) {
                tx = ox + in.getLeft() + (fw - sb.getWidth()) / 2 - sb.getMinX();
                ty = oy + in.getTop() + (fh - sb.getHeight()) / 2 - sb.getMinY();
            } else {
                tx = ox;
                ty = oy;
            }
            String m = "matrix(" + n(sx) + " 0 0 " + n(sy) + " " + n(tx) + " " + n(ty) + ")";
            if (tf != null) {
                out.append("<g transform=\"").append(tf).append("\">");
            }
            out.append("<path id=\"shape\" d=\"").append(esc(d)).append("\" transform=\"").append(m).append('"')
                    .append(paintAttr("fill", f.getFill(), ox + in.getLeft(), oy + in.getTop(), fw, fh)).append("/>");
            out.append(tf != null ? "</g>\n" : "\n");
        }
    }

    private void borderStroke(BorderStroke s, double w, double h, double ox, double oy, String tf, StringBuilder out) {
        Insets in = s.getInsets();
        double x = in.getLeft();
        double y = in.getTop();
        double bw = w - in.getLeft() - in.getRight();
        double bh = h - in.getTop() - in.getBottom();
        double wt = s.getWidths().getTop();
        double wr = s.getWidths().getRight();
        double wb = s.getWidths().getBottom();
        double wl = s.getWidths().getLeft();
        if (s.getWidths().isTopAsPercentage()) {
            wt *= bh;
            wb *= bh;
            wl *= bw;
            wr *= bw;
        }
        Paint pt = s.getTopStroke();
        boolean uniform = wt == wr && wt == wb && wt == wl
                && pt.equals(s.getRightStroke()) && pt.equals(s.getBottomStroke()) && pt.equals(s.getLeftStroke())
                && s.getTopStyle().equals(s.getBottomStyle()) && s.getTopStyle().equals(s.getLeftStyle())
                && s.getTopStyle().equals(s.getRightStyle());
        if (uniform) {
            if (wt <= 0 || isClear(pt) || s.getTopStyle() == BorderStrokeStyle.NONE) {
                return;
            }
            double[] rad = radii(s.getRadii(), bw, bh);
            double half = wt / 2;
            double[] inner = new double[8];
            for (int i = 0; i < 8; i++) {
                inner[i] = Math.max(0, rad[i] - half);
            }
            String dashMeta = "";
            if (s.getTopStyle().getDashArray() != null && !s.getTopStyle().getDashArray().isEmpty()) {
                StringBuilder dm = new StringBuilder();
                for (Double v : s.getTopStyle().getDashArray()) {
                    dm.append(' ').append(n(v));
                }
                dashMeta = "," + dm.toString().trim();
            }
            String meta = tf == null ? rectMeta("B", ox + x, oy + y, bw, bh, rad) + "," + n(wt) + dashMeta + "⟧" : "";
            out.append(roundRect("border" + meta, ox + x + half, oy + y + half, bw - wt, bh - wt, inner, tf))
                    .append(" fill=\"none\"").append(paintAttr("stroke", pt, ox + x, oy + y, bw, bh))
                    .append(" stroke-width=\"").append(n(wt)).append('"').append(dash(s.getTopStyle())).append("/>\n");
            return;
        }
        // Côtés différents (souvent : une seule bordure basse) : un rectangle plein par côté.
        side(out, "border-top", s.getTopStroke(), s.getTopStyle(), ox + x, oy + y, bw, wt, tf);
        side(out, "border-bottom", s.getBottomStroke(), s.getBottomStyle(), ox + x, oy + y + bh - wb, bw, wb, tf);
        side(out, "border-left", s.getLeftStroke(), s.getLeftStyle(), ox + x, oy + y + wt, wl, bh - wt - wb, tf);
        side(out, "border-right", s.getRightStroke(), s.getRightStyle(), ox + x + bw - wr, oy + y + wt, wr,
                bh - wt - wb, tf);
    }

    private void side(StringBuilder out, String name, Paint p, BorderStrokeStyle style, double x, double y,
                      double w, double h, String tf) {
        if (w <= 0 || h <= 0 || isClear(p) || style == BorderStrokeStyle.NONE) {
            return;
        }
        if (tf == null) {
            name += rectMeta("F", x, y, w, h, new double[8]) + "⟧";
        }
        out.append("<rect id=\"").append(name).append("\" x=\"").append(n(x)).append("\" y=\"").append(n(y))
                .append("\" width=\"").append(n(w)).append("\" height=\"").append(n(h)).append('"')
                .append(tfAttr(tf)).append(paintAttr("fill", p, x, y, w, h)).append("/>\n");
    }

    private static String dash(BorderStrokeStyle st) {
        if (st.getDashArray() == null || st.getDashArray().isEmpty()) {
            return "";
        }
        StringBuilder b = new StringBuilder(" stroke-dasharray=\"");
        for (int i = 0; i < st.getDashArray().size(); i++) {
            b.append(i == 0 ? "" : " ").append(n(st.getDashArray().get(i)));
        }
        return b.append('"').toString();
    }

    /** Rayons par coin {tlH, tlV, trH, trV, brH, brV, blH, blV}, réduits proportionnellement comme JavaFX. */
    private static double[] radii(CornerRadii c, double w, double h) {
        double[] r = {
                c.getTopLeftHorizontalRadius() * (c.isTopLeftHorizontalRadiusAsPercentage() ? w : 1),
                c.getTopLeftVerticalRadius() * (c.isTopLeftVerticalRadiusAsPercentage() ? h : 1),
                c.getTopRightHorizontalRadius() * (c.isTopRightHorizontalRadiusAsPercentage() ? w : 1),
                c.getTopRightVerticalRadius() * (c.isTopRightVerticalRadiusAsPercentage() ? h : 1),
                c.getBottomRightHorizontalRadius() * (c.isBottomRightHorizontalRadiusAsPercentage() ? w : 1),
                c.getBottomRightVerticalRadius() * (c.isBottomRightVerticalRadiusAsPercentage() ? h : 1),
                c.getBottomLeftHorizontalRadius() * (c.isBottomLeftHorizontalRadiusAsPercentage() ? w : 1),
                c.getBottomLeftVerticalRadius() * (c.isBottomLeftVerticalRadiusAsPercentage() ? h : 1)};
        double scale = 1;
        double top = r[0] + r[2];
        double bottom = r[6] + r[4];
        double left = r[1] + r[7];
        double right = r[3] + r[5];
        if (top > w) scale = Math.min(scale, w / top);
        if (bottom > w) scale = Math.min(scale, w / bottom);
        if (left > h) scale = Math.min(scale, h / left);
        if (right > h) scale = Math.min(scale, h / right);
        if (scale < 1) {
            for (int i = 0; i < 8; i++) r[i] *= scale;
        }
        return r;
    }

    private static String roundRect(String name, double x, double y, double w, double h, double[] r, String tf) {
        boolean same = true;
        for (double v : r) {
            if (Math.abs(v - r[0]) > 1e-6) {
                same = false;
                break;
            }
        }
        if (same) {
            StringBuilder b = new StringBuilder("<rect id=\"").append(name).append("\" x=\"").append(n(x))
                    .append("\" y=\"").append(n(y)).append("\" width=\"").append(n(Math.max(0, w)))
                    .append("\" height=\"").append(n(Math.max(0, h))).append('"');
            if (r[0] > 0) {
                b.append(" rx=\"").append(n(r[0])).append('"');
            }
            return b.append(tfAttr(tf)).toString();
        }
        String d = "M" + n(x + r[0]) + " " + n(y)
                + "H" + n(x + w - r[2])
                + (r[2] > 0 ? "A" + n(r[2]) + " " + n(r[3]) + " 0 0 1 " + n(x + w) + " " + n(y + r[3]) : "")
                + "V" + n(y + h - r[5])
                + (r[4] > 0 ? "A" + n(r[4]) + " " + n(r[5]) + " 0 0 1 " + n(x + w - r[4]) + " " + n(y + h) : "")
                + "H" + n(x + r[6])
                + (r[6] > 0 ? "A" + n(r[6]) + " " + n(r[7]) + " 0 0 1 " + n(x) + " " + n(y + h - r[7]) : "")
                + "V" + n(y + r[1])
                + (r[0] > 0 ? "A" + n(r[0]) + " " + n(r[1]) + " 0 0 1 " + n(x + r[0]) + " " + n(y) : "")
                + "Z";
        return "<path id=\"" + name + "\" d=\"" + d + "\"" + tfAttr(tf);
    }

    // ------------------------------------------------------------------ texte

    private void text(Text text, Transform t, StringBuilder out) {
        String s = text.getText();
        if (s == null || s.isBlank() || isClear(text.getFill())) {
            return;
        }
        Font font = text.getFont();
        String tf = tf(t);
        double ox = tf == null ? t.getTx() : 0;
        double oy = tf == null ? t.getTy() : 0;
        Bounds lb = text.getLayoutBounds();
        double baseline = lb.getMinY() + text.getBaselineOffset();

        if (!font.getFamily().startsWith(TEXT_FAMILY) && iconFont(font) != null) {
            glyphs(text, font, iconFont(font), ox, oy, baseline, tf, out);
            return;
        }

        // Retours à la ligne exactement là où JavaFX les a placés (position du curseur de chaque caractère).
        List<int[]> lines = new ArrayList<>();
        List<double[]> pos = new ArrayList<>();
        double firstTop = Double.NaN;
        double lastTop = Double.NaN;
        int start = 0;
        for (int i = 0; i <= s.length(); i++) {
            double[] caret = caret(text, i);
            if (caret == null) {
                continue;
            }
            if (Double.isNaN(firstTop)) {
                firstTop = caret[1];
            }
            if (i == 0) {
                lastTop = caret[1];
                pos.add(caret);
                continue;
            }
            if (Math.abs(caret[1] - lastTop) > 0.5 && i < s.length()) {
                lines.add(new int[]{start, i});
                start = i;
                lastTop = caret[1];
                pos.add(caret);
            }
        }
        lines.add(new int[]{start, s.length()});
        if (pos.isEmpty()) {
            pos.add(new double[]{lb.getMinX(), lb.getMinY()});
            firstTop = lb.getMinY();
        }

        double pitch = pos.size() > 1 ? pos.get(1)[1] - pos.get(0)[1] : 0;
        String align = switch (text.getTextAlignment()) {
            case CENTER -> "C";
            case RIGHT -> "R";
            case JUSTIFY -> "J";
            default -> "L";
        };
        String tmeta = " ⟦T=" + weight(font) + ";L=" + lines.size() + "," + n(pitch) + "," + n(ox + lb.getMinX()) + ","
                + n(lb.getWidth()) + "," + align + "," + (text.getWrappingWidth() > 0 && !s.contains("\n") ? 1 : 0) + "," + n(oy + baseline) + "⟧";
        out.append("<text id=\"").append(esc(layerName(text) + tmeta)).append('"').append(tfAttr(tf))
                .append(paintAttr("fill", text.getFill(), ox + lb.getMinX(), oy + lb.getMinY(), lb.getWidth(),
                        lb.getHeight()))
                .append(" font-family=\"").append(TEXT_FAMILY).append("\" font-size=\"").append(n(font.getSize()))
                .append("\" font-weight=\"").append(weight(font)).append('"');
        if (font.getStyle().toLowerCase(Locale.ROOT).contains("italic")) {
            out.append(" font-style=\"italic\"");
        }
        out.append(" xml:space=\"preserve\"");
        if (text.isUnderline()) {
            out.append(" text-decoration=\"underline\"");
        } else if (text.isStrikethrough()) {
            out.append(" text-decoration=\"line-through\"");
        }
        out.append('>');
        for (int i = 0; i < lines.size(); i++) {
            int[] ln = lines.get(i);
            String part = s.substring(ln[0], ln[1]);
            if (part.endsWith("\n")) {
                part = part.substring(0, part.length() - 1);
            }
            double[] p = i < pos.size() ? pos.get(i) : pos.get(pos.size() - 1);
            double y = baseline + (p[1] - firstTop);
            out.append("<tspan x=\"").append(n(ox + p[0])).append("\" y=\"").append(n(oy + y)).append("\">")
                    .append(esc(keepSpaces(part.stripTrailing()))).append("</tspan>");
        }
        out.append("</text>\n");
    }

    /**
     * L'import SVG de Figma fusionne les espaces consécutives (même avec xml:space) : toutes sauf la première
     * deviennent des espaces insécables, de même largeur, pour garder l'espacement exact (« ·  par semaine »).
     */
    private static String keepSpaces(String s) {
        return s.replaceAll("(?<= ) ", "\u00a0").replaceAll("^ ", "\u00a0");
    }

    /** {x, yHaut} du curseur placé avant le caractère {@code i}, en coordonnées locales du texte. */
    private static double[] caret(Text text, int i) {
        PathElement[] els = text.caretShape(i, true);
        if (els == null || els.length == 0 || !(els[0] instanceof MoveTo m)) {
            return null;
        }
        double top = m.getY();
        if (els.length > 1 && els[1] instanceof LineTo l) {
            top = Math.min(top, l.getY());
        }
        return new double[]{m.getX(), top};
    }

    private static int weight(Font f) {
        String name = (f.getName() + " " + f.getStyle()).toLowerCase(Locale.ROOT).replace(" ", "");
        if (name.contains("extrabold")) return 800;
        if (name.contains("semibold")) return 600;
        if (name.contains("bold")) return 700;
        if (name.contains("medium")) return 500;
        if (name.contains("light")) return 300;
        return 400;
    }

    /** Police d'icônes (Feather, fournie par Ikonli), chargée côté AWT pour en extraire les contours. */
    private static java.awt.Font iconFont(Font font) {
        String fam = font.getFamily().toLowerCase(Locale.ROOT);
        if (!fam.contains("feather")) {
            return null;
        }
        return AWT_FONTS.computeIfAbsent("feather", k -> {
            try (InputStream in = SvgExporter.class.getResourceAsStream(
                    "/META-INF/resources/feather/4.28/fonts/feather.ttf")) {
                return in == null ? null : java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, in);
            } catch (IOException | java.awt.FontFormatException e) {
                return null;
            }
        });
    }

    private void glyphs(Text text, Font font, java.awt.Font awt, double ox, double oy, double baseline, String tf,
                        StringBuilder out) {
        java.awt.Font sized = awt.deriveFont((float) font.getSize());
        var frc = new java.awt.font.FontRenderContext(null, true, true);
        var gv = sized.createGlyphVector(frc, text.getText());
        java.awt.Shape outline = gv.getOutline((float) (ox + text.getLayoutBounds().getMinX()), (float) (oy + baseline));
        StringBuilder d = new StringBuilder();
        PathIterator it = outline.getPathIterator(null);
        double[] c = new double[6];
        while (!it.isDone()) {
            switch (it.currentSegment(c)) {
                case PathIterator.SEG_MOVETO -> d.append('M').append(n(c[0])).append(' ').append(n(c[1]));
                case PathIterator.SEG_LINETO -> d.append('L').append(n(c[0])).append(' ').append(n(c[1]));
                case PathIterator.SEG_QUADTO -> d.append('Q').append(n(c[0])).append(' ').append(n(c[1])).append(' ')
                        .append(n(c[2])).append(' ').append(n(c[3]));
                case PathIterator.SEG_CUBICTO -> d.append('C').append(n(c[0])).append(' ').append(n(c[1])).append(' ')
                        .append(n(c[2])).append(' ').append(n(c[3])).append(' ').append(n(c[4])).append(' ')
                        .append(n(c[5]));
                case PathIterator.SEG_CLOSE -> d.append('Z');
                default -> { }
            }
            it.next();
        }
        if (d.isEmpty()) {
            return;
        }
        String name = text instanceof org.kordamp.ikonli.javafx.FontIcon fi && fi.getIconCode() != null
                ? "icon " + fi.getIconCode().getDescription() : "icon";
        Bounds b = text.getLayoutBounds();
        out.append("<path id=\"").append(esc(name)).append("\" fill-rule=\"nonzero\" d=\"").append(d).append('"')
                .append(tfAttr(tf)).append(paintAttr("fill", text.getFill(), ox + b.getMinX(), oy + b.getMinY(),
                        b.getWidth(), b.getHeight())).append("/>\n");
    }

    // ------------------------------------------------------------------ formes

    private void shape(Shape s, Transform t, StringBuilder out) {
        String tf = tf(t);
        double ox = tf == null ? t.getTx() : 0;
        double oy = tf == null ? t.getTy() : 0;
        Bounds b = s.getBoundsInLocal();
        String geom;
        String name = esc(layerName(s));
        if (s instanceof Rectangle r) {
            geom = "<rect id=\"" + name + "\" x=\"" + n(ox + r.getX()) + "\" y=\"" + n(oy + r.getY()) + "\" width=\""
                    + n(r.getWidth()) + "\" height=\"" + n(r.getHeight()) + "\""
                    + (r.getArcWidth() > 0 ? " rx=\"" + n(r.getArcWidth() / 2) + "\" ry=\"" + n(r.getArcHeight() / 2) + "\"" : "");
        } else if (s instanceof Circle c) {
            geom = "<circle id=\"" + name + "\" cx=\"" + n(ox + c.getCenterX()) + "\" cy=\"" + n(oy + c.getCenterY())
                    + "\" r=\"" + n(c.getRadius()) + "\"";
        } else if (s instanceof Ellipse e) {
            geom = "<ellipse id=\"" + name + "\" cx=\"" + n(ox + e.getCenterX()) + "\" cy=\"" + n(oy + e.getCenterY())
                    + "\" rx=\"" + n(e.getRadiusX()) + "\" ry=\"" + n(e.getRadiusY()) + "\"";
        } else if (s instanceof Line l) {
            geom = "<line id=\"" + name + "\" x1=\"" + n(ox + l.getStartX()) + "\" y1=\"" + n(oy + l.getStartY())
                    + "\" x2=\"" + n(ox + l.getEndX()) + "\" y2=\"" + n(oy + l.getEndY()) + "\"";
        } else if (s instanceof Polyline || s instanceof Polygon) {
            List<Double> pts = s instanceof Polyline pl ? pl.getPoints() : ((Polygon) s).getPoints();
            StringBuilder p = new StringBuilder();
            for (int i = 0; i + 1 < pts.size(); i += 2) {
                p.append(i == 0 ? "" : " ").append(n(ox + pts.get(i))).append(',').append(n(oy + pts.get(i + 1)));
            }
            geom = "<" + (s instanceof Polyline ? "polyline" : "polygon") + " id=\"" + name + "\" points=\"" + p + "\"";
        } else if (s instanceof Path path) {
            geom = "<path id=\"" + name + "\" d=\"" + pathData(path.getElements(), ox, oy) + "\"";
        } else if (s instanceof SVGPath sp) {
            geom = "<path id=\"" + name + "\" d=\"" + sp.getContent() + "\""
                    + (tf == null ? " transform=\"translate(" + n(ox) + " " + n(oy) + ")\"" : "");
        } else {
            return;
        }
        StringBuilder a = new StringBuilder(geom).append(tfAttr(tf));
        Paint fill = s.getFill();
        if (fill == null || isClear(fill) || s instanceof Line || s instanceof Polyline) {
            a.append(" fill=\"none\"");
        } else {
            a.append(paintAttr("fill", fill, ox + b.getMinX(), oy + b.getMinY(), b.getWidth(), b.getHeight()));
        }
        Paint stroke = s.getStroke();
        if (stroke != null && !isClear(stroke) && s.getStrokeWidth() > 0) {
            a.append(paintAttr("stroke", stroke, ox + b.getMinX(), oy + b.getMinY(), b.getWidth(), b.getHeight()))
                    .append(" stroke-width=\"").append(n(s.getStrokeWidth())).append('"');
            if (s.getStrokeLineCap() != StrokeLineCap.BUTT) {
                a.append(" stroke-linecap=\"").append(s.getStrokeLineCap() == StrokeLineCap.ROUND ? "round" : "square")
                        .append('"');
            }
            if (s.getStrokeLineJoin() != StrokeLineJoin.MITER) {
                a.append(" stroke-linejoin=\"")
                        .append(s.getStrokeLineJoin() == StrokeLineJoin.ROUND ? "round" : "bevel").append('"');
            }
            if (!s.getStrokeDashArray().isEmpty()) {
                a.append(" stroke-dasharray=\"");
                for (int i = 0; i < s.getStrokeDashArray().size(); i++) {
                    a.append(i == 0 ? "" : " ").append(n(s.getStrokeDashArray().get(i)));
                }
                a.append('"');
            }
        }
        out.append(a).append("/>\n");
    }

    private static String pathData(List<PathElement> els, double ox, double oy) {
        StringBuilder d = new StringBuilder();
        double cx = 0;
        double cy = 0;
        double sx = 0;
        double sy = 0;
        for (PathElement e : els) {
            boolean abs = e.isAbsolute();
            double bx = abs ? 0 : cx;
            double by = abs ? 0 : cy;
            if (e instanceof MoveTo m) {
                cx = bx + m.getX();
                cy = by + m.getY();
                sx = cx;
                sy = cy;
                d.append('M').append(n(ox + cx)).append(' ').append(n(oy + cy));
            } else if (e instanceof LineTo l) {
                cx = bx + l.getX();
                cy = by + l.getY();
                d.append('L').append(n(ox + cx)).append(' ').append(n(oy + cy));
            } else if (e instanceof HLineTo hl) {
                cx = bx + hl.getX();
                d.append('L').append(n(ox + cx)).append(' ').append(n(oy + cy));
            } else if (e instanceof VLineTo vl) {
                cy = by + vl.getY();
                d.append('L').append(n(ox + cx)).append(' ').append(n(oy + cy));
            } else if (e instanceof CubicCurveTo c) {
                d.append('C').append(n(ox + bx + c.getControlX1())).append(' ').append(n(oy + by + c.getControlY1()))
                        .append(' ').append(n(ox + bx + c.getControlX2())).append(' ')
                        .append(n(oy + by + c.getControlY2())).append(' ');
                cx = bx + c.getX();
                cy = by + c.getY();
                d.append(n(ox + cx)).append(' ').append(n(oy + cy));
            } else if (e instanceof QuadCurveTo q) {
                d.append('Q').append(n(ox + bx + q.getControlX())).append(' ').append(n(oy + by + q.getControlY()))
                        .append(' ');
                cx = bx + q.getX();
                cy = by + q.getY();
                d.append(n(ox + cx)).append(' ').append(n(oy + cy));
            } else if (e instanceof ArcTo a) {
                cx = bx + a.getX();
                cy = by + a.getY();
                d.append('A').append(n(a.getRadiusX())).append(' ').append(n(a.getRadiusY())).append(' ')
                        .append(n(a.getXAxisRotation())).append(' ').append(a.isLargeArcFlag() ? 1 : 0).append(' ')
                        .append(a.isSweepFlag() ? 1 : 0).append(' ').append(n(ox + cx)).append(' ').append(n(oy + cy));
            } else if (e instanceof ClosePath) {
                d.append('Z');
                cx = sx;
                cy = sy;
            }
        }
        return d.toString();
    }

    // ------------------------------------------------------------------ images

    private void image(ImageView iv, Transform t, StringBuilder out) {
        Image img = iv.getImage();
        if (img == null || img.getWidth() <= 0) {
            return;
        }
        String data = imageData.computeIfAbsent(img, SvgExporter::png);
        if (data == null) {
            return;
        }
        String tf = tf(t);
        double ox = tf == null ? t.getTx() : 0;
        double oy = tf == null ? t.getTy() : 0;
        Bounds b = iv.getLayoutBounds();
        out.append("<image id=\"image\" x=\"").append(n(ox + b.getMinX())).append("\" y=\"").append(n(oy + b.getMinY()))
                .append("\" width=\"").append(n(b.getWidth())).append("\" height=\"").append(n(b.getHeight()))
                .append("\" preserveAspectRatio=\"none\"").append(tfAttr(tf))
                .append(" xlink:href=\"data:image/png;base64,").append(data).append("\"/>\n");
    }

    private static String png(Image img) {
        int w = (int) img.getWidth();
        int h = (int) img.getHeight();
        PixelReader r = img.getPixelReader();
        if (r == null) {
            return null;
        }
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                bi.setRGB(x, y, r.getArgb(x, y));
            }
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(bi, "png", bytes);
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (IOException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ découpe, effets, peintures

    private String clipPath(Node owner, Node clip) {
        Transform t = owner.getLocalToSceneTransform();
        String tf = tf(t);
        double ox = tf == null ? t.getTx() : 0;
        double oy = tf == null ? t.getTy() : 0;
        String shape;
        if (clip instanceof Rectangle r) {
            double tx = ox + r.getX() + r.getTranslateX() + r.getLayoutX();
            double ty = oy + r.getY() + r.getTranslateY() + r.getLayoutY();
            shape = "<rect x=\"" + n(tx) + "\" y=\"" + n(ty) + "\" width=\"" + n(r.getWidth()) + "\" height=\""
                    + n(r.getHeight()) + "\""
                    + (r.getArcWidth() > 0 ? " rx=\"" + n(r.getArcWidth() / 2) + "\" ry=\"" + n(r.getArcHeight() / 2) + "\"" : "")
                    + tfAttr(tf) + "/>";
        } else if (clip instanceof Circle c) {
            shape = "<circle cx=\"" + n(ox + c.getCenterX() + c.getLayoutX()) + "\" cy=\""
                    + n(oy + c.getCenterY() + c.getLayoutY()) + "\" r=\"" + n(c.getRadius()) + "\"" + tfAttr(tf) + "/>";
        } else {
            Bounds b = owner.localToScene(clip.getBoundsInParent());
            shape = "<rect x=\"" + n(b.getMinX()) + "\" y=\"" + n(b.getMinY()) + "\" width=\"" + n(b.getWidth())
                    + "\" height=\"" + n(b.getHeight()) + "\"/>";
        }
        String id = "clip" + (++ids);
        defs.append("<clipPath id=\"").append(id).append("\">").append(shape).append("</clipPath>\n");
        return id;
    }

    /** Ombre portée : même motif de filtre que les exports SVG de Figma, pour être reconnue à l'import. */
    private String effect(Effect e, Bounds b) {
        if (!(e instanceof DropShadow ds)) {
            return null;
        }
        Color c = ds.getColor();
        double sigma = ds.getRadius() / 3.0;
        double pad = ds.getRadius() * 2 + Math.max(Math.abs(ds.getOffsetX()), Math.abs(ds.getOffsetY()));
        String id = "shadow" + (++ids);
        defs.append("<filter id=\"").append(id).append("\" x=\"").append(n(b.getMinX() - pad)).append("\" y=\"")
                .append(n(b.getMinY() - pad)).append("\" width=\"").append(n(b.getWidth() + 2 * pad))
                .append("\" height=\"").append(n(b.getHeight() + 2 * pad))
                .append("\" filterUnits=\"userSpaceOnUse\" color-interpolation-filters=\"sRGB\">")
                .append("<feFlood flood-opacity=\"0\" result=\"BackgroundImageFix\"/>")
                .append("<feColorMatrix in=\"SourceAlpha\" type=\"matrix\" values=\"0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 127 0\" result=\"hardAlpha\"/>")
                .append("<feOffset dx=\"").append(n(ds.getOffsetX())).append("\" dy=\"").append(n(ds.getOffsetY())).append("\"/>")
                .append("<feGaussianBlur stdDeviation=\"").append(n(sigma)).append("\"/>")
                .append("<feColorMatrix type=\"matrix\" values=\"0 0 0 0 ").append(n(c.getRed())).append(" 0 0 0 0 ")
                .append(n(c.getGreen())).append(" 0 0 0 0 ").append(n(c.getBlue())).append(" 0 0 0 ")
                .append(n(c.getOpacity())).append(" 0\"/>")
                .append("<feBlend mode=\"normal\" in2=\"BackgroundImageFix\" result=\"effect1_dropShadow\"/>")
                .append("<feBlend mode=\"normal\" in=\"SourceGraphic\" in2=\"effect1_dropShadow\" result=\"shape\"/>")
                .append("</filter>\n");
        return id;
    }

    private String paintAttr(String attr, Paint p, double x, double y, double w, double h) {
        if (p instanceof Color c) {
            String s = " " + attr + "=\"" + hex(c) + "\"";
            if (c.getOpacity() < 1) {
                s += " " + attr + "-opacity=\"" + n(c.getOpacity()) + "\"";
            }
            return s;
        }
        if (p instanceof LinearGradient g) {
            String id = "grad" + (++ids);
            double x1 = g.isProportional() ? x + g.getStartX() * w : g.getStartX();
            double y1 = g.isProportional() ? y + g.getStartY() * h : g.getStartY();
            double x2 = g.isProportional() ? x + g.getEndX() * w : g.getEndX();
            double y2 = g.isProportional() ? y + g.getEndY() * h : g.getEndY();
            defs.append("<linearGradient id=\"").append(id).append("\" gradientUnits=\"userSpaceOnUse\" x1=\"")
                    .append(n(x1)).append("\" y1=\"").append(n(y1)).append("\" x2=\"").append(n(x2)).append("\" y2=\"")
                    .append(n(y2)).append('"');
            if (g.getCycleMethod() == CycleMethod.REFLECT) {
                defs.append(" spreadMethod=\"reflect\"");
            } else if (g.getCycleMethod() == CycleMethod.REPEAT) {
                defs.append(" spreadMethod=\"repeat\"");
            }
            defs.append('>');
            stops(g.getStops());
            defs.append("</linearGradient>\n");
            return " " + attr + "=\"url(#" + id + ")\"";
        }
        if (p instanceof RadialGradient g) {
            String id = "grad" + (++ids);
            double cx = g.isProportional() ? x + g.getCenterX() * w : g.getCenterX();
            double cy = g.isProportional() ? y + g.getCenterY() * h : g.getCenterY();
            double r = g.isProportional() ? g.getRadius() * Math.max(w, h) : g.getRadius();
            defs.append("<radialGradient id=\"").append(id).append("\" gradientUnits=\"userSpaceOnUse\" cx=\"")
                    .append(n(cx)).append("\" cy=\"").append(n(cy)).append("\" r=\"").append(n(r)).append("\">");
            stops(g.getStops());
            defs.append("</radialGradient>\n");
            return " " + attr + "=\"url(#" + id + ")\"";
        }
        return " " + attr + "=\"none\"";
    }

    private void stops(List<Stop> stops) {
        for (Stop s : stops) {
            defs.append("<stop offset=\"").append(n(s.getOffset())).append("\" stop-color=\"").append(hex(s.getColor()))
                    .append('"');
            if (s.getColor().getOpacity() < 1) {
                defs.append(" stop-opacity=\"").append(n(s.getColor().getOpacity())).append('"');
            }
            defs.append("/>");
        }
    }

    private static boolean isClear(Paint p) {
        return p == null || (p instanceof Color c && c.getOpacity() <= 0.001);
    }

    private static String hex(Color c) {
        return String.format("#%02x%02x%02x", Math.round(c.getRed() * 255), Math.round(c.getGreen() * 255),
                Math.round(c.getBlue() * 255));
    }

    /** null si la transformation est une simple translation (cas courant), sinon un attribut matrix(...). */
    private static String tf(Transform t) {
        if (Math.abs(t.getMxx() - 1) < 1e-9 && Math.abs(t.getMyy() - 1) < 1e-9 && Math.abs(t.getMxy()) < 1e-9
                && Math.abs(t.getMyx()) < 1e-9) {
            return null;
        }
        return "matrix(" + n(t.getMxx()) + " " + n(t.getMyx()) + " " + n(t.getMxy()) + " " + n(t.getMyy()) + " "
                + n(t.getTx()) + " " + n(t.getTy()) + ")";
    }

    private static String tfAttr(String tf) {
        return tf == null ? "" : " transform=\"" + tf + "\"";
    }

    private static double[] intersect(double[] a, double[] b) {
        double x1 = Math.max(a[0], b[0]);
        double y1 = Math.max(a[1], b[1]);
        double x2 = Math.min(a[2], b[2]);
        double y2 = Math.min(a[3], b[3]);
        return x2 <= x1 || y2 <= y1 ? null : new double[]{x1, y1, x2, y2};
    }

    private static boolean intersects(double[] c, Bounds b) {
        return b.getMaxX() > c[0] && b.getMinX() < c[2] && b.getMaxY() > c[1] && b.getMinY() < c[3];
    }

    private static String n(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-4) {
            return Long.toString(Math.round(v));
        }
        String s = String.format(Locale.ROOT, "%.3f", v);
        s = s.replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    private static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\n', '\r', '\t' -> b.append(' ');
                default -> {
                    if (ch >= 0x20) {
                        b.append(ch);
                    }
                }
            }
        }
        return b.toString();
    }
}
