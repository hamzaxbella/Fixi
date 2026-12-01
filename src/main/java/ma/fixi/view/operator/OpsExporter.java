package ma.fixi.view.operator;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.transform.Transform;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import ma.fixi.view.Navigator;
import ma.fixi.view.chart.ChartSupport;
import ma.fixi.view.chart.Charts;
import ma.fixi.view.chart.LineChartView;
import ma.fixi.view.component.Images;
import ma.fixi.view.operator.OpsAnalytics.CityRow;
import ma.fixi.view.operator.OpsAnalytics.Kpi;

/**
 * Génère les documents du portail opérateur à partir des données filtrées, entièrement côté poste :
 * CSV (séparateur « ; » et BOM UTF-8, lisible directement par Excel en français) ou PDF A4.
 *
 * <p>Les pages PDF sont des nœuds JavaFX mis en page avec la feuille de style de l'application,
 * capturés en haute résolution puis assemblés par {@link PdfWriter}. Doit être appelé sur le thread JavaFX.</p>
 */
public final class OpsExporter {

    public enum Format {
        PDF("PDF", "pdf"), CSV("CSV (Excel)", "csv");

        private final String label;
        private final String extension;

        Format(String label, String extension) {
            this.label = label;
            this.extension = extension;
        }

        public String getLabel() {
            return label;
        }

        public String getExtension() {
            return extension;
        }
    }

    /** Modèles de documents proposés. */
    public enum Report {
        SUMMARY("Synthèse des indicateurs", "Indicateurs clés, évolution, répartitions et performance par ville.",
                "fth-pie-chart", "synthese-indicateurs"),
        INTERVENTIONS("Liste des interventions", "Une ligne par demande, avec statut, montant, délai et note.",
                "fth-list", "interventions"),
        CITIES("Performance par ville", "Volume, conversion, délai de réponse et satisfaction par ville.",
                "fth-map-pin", "performance-villes"),
        ARTISANS("Classement des artisans", "Interventions gagnées, volume d'affaires et note par artisan.",
                "fth-award", "classement-artisans");

        private final String label;
        private final String description;
        private final String icon;
        private final String slug;

        Report(String label, String description, String icon, String slug) {
            this.label = label;
            this.description = description;
            this.icon = icon;
            this.slug = slug;
        }

        public String getLabel() {
            return label;
        }

        public String getDescription() {
            return description;
        }

        public String getIcon() {
            return icon;
        }

        public String getSlug() {
            return slug;
        }
    }

    /** Lignes maximum dans un PDF de liste (le CSV contient toujours tout). */
    public static final int PDF_MAX_ROWS = 300;

    private static final int PAGE_W = 794;   // A4 à 96 dpi
    private static final int PAGE_H = 1123;
    private static final double SCALE = 2;   // rendu net à l'impression
    private static final Locale FR = Locale.FRANCE;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm");
    private static final DateTimeFormatter GENERATED = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm", FR);

    private OpsExporter() {
    }

    public static String defaultFileName(Report report, Format format) {
        return "fixi-" + report.getSlug() + "-" + STAMP.format(LocalDateTime.now()) + "." + format.getExtension();
    }

    /** Écrit le document et l'ajoute à l'historique de la session. */
    public static OpsState.ExportEntry export(Report report, Format format, OpsAnalytics data, OpsFilter filter,
                                              Path file) throws IOException {
        int rows = switch (report) {
            case SUMMARY -> data.kpis().size();
            case INTERVENTIONS -> data.records().size();
            case CITIES -> data.byCity().size();
            case ARTISANS -> data.byArtisan().size();
        };
        long bytes = format == Format.CSV ? writeCsv(report, data, file) : writePdf(report, data, filter, file);
        OpsState.ExportEntry entry = new OpsState.ExportEntry(file.getFileName().toString(), report.getLabel(),
                format == Format.CSV ? "CSV" : "PDF", rows, bytes, LocalDateTime.now(), file);
        OpsState.addExport(entry);
        return entry;
    }

    // ---------- CSV ----------

    static long writeCsv(Report report, OpsAnalytics data, Path file) throws IOException {
        List<List<String>> table = table(report, data, Integer.MAX_VALUE);
        StringBuilder sb = new StringBuilder("﻿");
        for (List<String> row : table) {
            sb.append(String.join(";", row.stream().map(OpsExporter::csvCell).toList())).append("\r\n");
        }
        byte[] bytes = sb.toString().getBytes(StandardCharsets.UTF_8);
        Files.write(file, bytes);
        return bytes.length;
    }

    private static String csvCell(String v) {
        if (v == null) return "";
        if (v.contains(";") || v.contains("\"") || v.contains("\n")) {
            return "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }

    private static String num(double v, int decimals) {
        NumberFormat nf = NumberFormat.getNumberInstance(FR);
        nf.setGroupingUsed(false);
        nf.setMinimumFractionDigits(decimals);
        nf.setMaximumFractionDigits(decimals);
        String out = nf.format(v);
        return out.matches("-0(,0+)?") ? out.substring(1) : out;
    }

    /** Contenu tabulaire d'un rapport : première ligne = en-têtes. */
    static List<List<String>> table(Report report, OpsAnalytics data, int maxRows) {
        List<List<String>> t = new ArrayList<>();
        switch (report) {
            case SUMMARY -> {
                t.add(List.of("Indicateur", "Unité", "Période", "Période précédente", "Variation", "Unité de variation"));
                for (Kpi k : data.kpis()) {
                    String unit = switch (k.unit()) {
                        case COUNT -> "demandes";
                        case MAD -> "MAD";
                        case PERCENT -> "%";
                        case HOURS -> "heures";
                        case RATING -> "note sur 5";
                    };
                    int dec = k.unit() == OpsAnalytics.Unit.COUNT || k.unit() == OpsAnalytics.Unit.MAD ? 0 : 2;
                    t.add(List.of(k.label(), unit, num(k.value(), dec), num(k.previous(), dec), num(k.delta(), 1),
                            k.unit() == OpsAnalytics.Unit.PERCENT ? "points" : "%"));
                }
            }
            case INTERVENTIONS -> {
                t.add(List.of("Référence", "Date", "Ville", "Métier", "Statut", "Urgence", "Type de client",
                        "Devis reçus", "Montant (MAD)", "Délai 1re rép. (h)", "Note", "Artisan",
                        "Artisan vérifié", "Client"));
                data.records().stream().limit(maxRows).forEach(r -> t.add(List.of(r.reference(),
                        ma.fixi.util.Formats.date(r.createdAt()), r.city(), r.trade(), r.status().getLabel(),
                        r.urgency().getLabel(), r.clientType().getLabel(), String.valueOf(r.quotes()),
                        r.isWon() ? num(r.amount(), 0) : "", r.hasQuote() ? num(r.firstResponseHours(), 1) : "",
                        r.isRated() ? String.valueOf(r.rating()) : "", r.artisan(),
                        r.hasQuote() ? (r.artisanVerified() ? "Oui" : "Non") : "", r.client())));
            }
            case CITIES -> {
                t.add(List.of("Ville", "Demandes", "Volume d'affaires (MAD)", "Taux de conversion (%)",
                        "Délai moyen 1re réponse (h)", "Note moyenne"));
                for (CityRow c : data.byCity()) {
                    t.add(List.of(c.city(), String.valueOf(c.requests()), num(c.revenue(), 0), num(c.conversion(), 1),
                            num(c.avgResponse(), 1), c.avgRating() > 0 ? num(c.avgRating(), 2) : ""));
                }
            }
            case ARTISANS -> {
                t.add(List.of("Artisan", "Métier", "Ville", "Vérifié", "Interventions gagnées",
                        "Volume d'affaires (MAD)", "Note moyenne", "Délai moyen 1re réponse (h)"));
                data.byArtisan().stream().limit(maxRows).forEach(a -> t.add(List.of(a.artisan(), a.trade(), a.city(),
                        a.verified() ? "Oui" : "Non", String.valueOf(a.jobs()), num(a.revenue(), 0),
                        a.avgRating() > 0 ? num(a.avgRating(), 2) : "", num(a.avgResponse(), 1))));
            }
        }
        return t;
    }

    // ---------- PDF ----------

    static long writePdf(Report report, OpsAnalytics data, OpsFilter filter, Path file) throws IOException {
        List<Region> pages = new ArrayList<>();
        if (report == Report.SUMMARY) {
            pages.add(summaryPage(data, filter));
            pages.add(tablePage(report, "Performance par ville", table(Report.CITIES, data, 50), data, filter, 2,
                    null));
        } else {
            List<List<String>> table = table(report, data, PDF_MAX_ROWS);
            List<String> header = table.get(0);
            List<List<String>> body = table.subList(1, table.size());
            int perPage = 30;
            int total = Math.max(1, (int) Math.ceil(body.size() / (double) perPage));
            String note = report == Report.INTERVENTIONS && data.records().size() > PDF_MAX_ROWS
                    ? "PDF limité aux " + PDF_MAX_ROWS + " interventions les plus récentes sur "
                    + OpsFormat.count(data.records().size()) + ". Utilisez l'export CSV pour la liste complète."
                    : null;
            for (int p = 0; p < total; p++) {
                List<List<String>> chunk = new ArrayList<>();
                chunk.add(header);
                chunk.addAll(body.subList(p * perPage, Math.min(body.size(), (p + 1) * perPage)));
                pages.add(tablePage(report, report.getLabel(), chunk, data, filter, p + 1, p == 0 ? note : null));
            }
        }
        List<PdfWriter.Page> rendered = new ArrayList<>();
        for (int i = 0; i < pages.size(); i++) {
            rendered.add(render(withFooter(pages.get(i), i + 1, pages.size())));
        }
        return PdfWriter.write(file, "Fixi — " + report.getLabel(), rendered);
    }

    private static VBox pageShell(String title, OpsAnalytics data, OpsFilter filter) {
        ImageView logo = new ImageView(Images.load(Images.LOGO));
        logo.setFitHeight(34);
        logo.setPreserveRatio(true);
        Label brand = new Label("Fixi");
        brand.getStyleClass().add("report-brand");
        Label sub = new Label("Portail opérateur");
        sub.getStyleClass().add("text-subtle");
        VBox brandText = new VBox(0, brand, sub);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label generated = new Label("Généré le " + GENERATED.format(LocalDateTime.now()));
        generated.getStyleClass().add("text-subtle");
        HBox top = new HBox(12, logo, brandText, spacer, generated);
        top.setAlignment(Pos.CENTER_LEFT);

        Label heading = new Label(title);
        heading.getStyleClass().add("report-title");
        String scope = "Période : " + ma.fixi.util.Formats.date(data.start()) + " – "
                + ma.fixi.util.Formats.date(data.end());
        List<String> crit = filter.chips().stream().map(OpsFilter.Chip::label).toList();
        Label scopeLabel = new Label(scope + "   ·   Filtres : " + (crit.isEmpty() ? "aucun" : String.join(", ", crit)));
        scopeLabel.getStyleClass().add("text-muted");
        scopeLabel.setWrapText(true);

        Region rule = new Region();
        rule.getStyleClass().add("divider");
        VBox page = new VBox(14, top, rule, heading, scopeLabel);
        page.getStyleClass().add("report-page");
        page.setPadding(new Insets(40, 48, 40, 48));
        return page;
    }

    private static Region summaryPage(OpsAnalytics data, OpsFilter filter) {
        VBox page = pageShell("Synthèse des indicateurs", data, filter);
        GridPane kpis = new GridPane();
        kpis.setHgap(12);
        kpis.setVgap(12);
        for (int i = 0; i < 3; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100 / 3.0);
            kpis.getColumnConstraints().add(cc);
        }
        List<Kpi> list = data.kpis();
        for (int i = 0; i < list.size(); i++) {
            Kpi k = list.get(i);
            Label name = new Label(k.label());
            name.getStyleClass().add("text-muted");
            Label value = new Label(OpsFormat.value(k));
            value.getStyleClass().add("report-kpi-value");
            Label delta = new Label(OpsFormat.delta(k) + " vs période préc.");
            delta.getStyleClass().addAll("report-delta", k.improving() ? "text-success" : "text-danger");
            VBox tile = new VBox(4, name, value, delta);
            tile.getStyleClass().add("report-tile");
            kpis.add(tile, i % 3, i / 3);
        }

        OpsAnalytics.TimeSeries ts = data.requestsOverTime();
        LineChartView line = new LineChartView();
        line.setPrefSize(PAGE_W - 96, 250);
        List<LineChartView.Series> series = new ArrayList<>();
        int slot = 1;
        for (var e : ts.series().entrySet()) {
            series.add(new LineChartView.Series(e.getKey(), slot == 1 ? "Reçues" : "Terminées", e.getValue(), slot++));
        }
        line.setData(ts.labels(), ts.tooltips(), series, OpsFormat::count, OpsFormat::count);
        VBox lineCard = section("Évolution des demandes (" + ts.granularity().getLabel() + ")",
                new VBox(8, ChartSupport.legend(List.copyOf(ts.series().keySet()), true), line));

        VBox status = section("Répartition par statut", Charts.segmentedBar(data.byStatusGroup()));
        VBox trades = section("Demandes par métier", Charts.rankedBars(data.byTrade(), OpsFormat::count));
        HBox.setHgrow(status, Priority.ALWAYS);
        HBox.setHgrow(trades, Priority.ALWAYS);
        status.setPrefWidth(0);
        trades.setPrefWidth(0);
        HBox row = new HBox(12, status, trades);

        page.getChildren().addAll(kpis, lineCard, row);
        return page;
    }

    private static VBox section(String title, Node content) {
        Label t = new Label(title);
        t.getStyleClass().add("h3");
        VBox box = new VBox(12, t, content);
        box.getStyleClass().add("report-section");
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    private static Region tablePage(Report report, String title, List<List<String>> rows, OpsAnalytics data,
                                    OpsFilter filter, int pageNo, String note) {
        VBox page = pageShell(pageNo > 1 && report != Report.SUMMARY ? title + " (suite)" : title, data, filter);
        if (note != null) {
            Label n = new Label(note);
            n.getStyleClass().add("report-note");
            n.setWrapText(true);
            page.getChildren().add(n);
        }
        // Colonnes réduites pour tenir sur une page A4 portrait.
        int[] keep = switch (report) {
            case INTERVENTIONS -> new int[]{0, 1, 2, 3, 4, 8, 9, 10, 11};
            default -> null;
        };
        GridPane grid = new GridPane();
        grid.getStyleClass().add("report-table");
        // Largeur de chaque colonne = texte le plus large mesuré avec la police réelle (+ marges),
        // réduite proportionnellement si l'ensemble dépasse la largeur de la page.
        List<Integer> kept = new ArrayList<>();
        for (int i = 0; i < rows.get(0).size(); i++) {
            final int col = i;
            if (keep == null || java.util.Arrays.stream(keep).anyMatch(k -> k == col)) kept.add(i);
        }
        javafx.scene.text.Font body = javafx.scene.text.Font.font("Plus Jakarta Sans", 10);
        javafx.scene.text.Font head = javafx.scene.text.Font.font("Plus Jakarta Sans SemiBold", 9.5);
        double[] widths = new double[kept.size()];
        double sum = 0;
        for (int k = 0; k < kept.size(); k++) {
            int i = kept.get(k);
            double w = Math.min(textWidth(rows.get(0).get(i), head), 140);
            for (List<String> row : rows.subList(1, rows.size())) w = Math.max(w, textWidth(row.get(i), body));
            widths[k] = w + 14;
            sum += widths[k];
        }
        double available = PAGE_W - 96;
        double scale = sum > available ? available / sum : 1;
        for (double w : widths) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPrefWidth(Math.floor(w * scale));
            cc.setMinWidth(Math.floor(w * scale));
            grid.getColumnConstraints().add(cc);
        }
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            int c = 0;
            for (int i = 0; i < row.size(); i++) {
                final int col = i;
                if (keep != null && java.util.Arrays.stream(keep).noneMatch(k -> k == col)) continue;
                Label cell = new Label(row.get(i));
                cell.getStyleClass().add(r == 0 ? "report-th" : "report-td");
                if (r > 0 && r % 2 == 0) cell.getStyleClass().add("report-td-alt");
                cell.setMaxWidth(Double.MAX_VALUE);
                cell.setMaxHeight(Double.MAX_VALUE);
                cell.setWrapText(r == 0);
                grid.add(cell, c++, r);
            }
        }
        page.getChildren().add(grid);
        return page;
    }

    private static double textWidth(String s, javafx.scene.text.Font font) {
        javafx.scene.text.Text t = new javafx.scene.text.Text(s);
        t.setFont(font);
        return t.getLayoutBounds().getWidth();
    }

    private static Region withFooter(Region page, int index, int total) {
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        Label footer = new Label("Fixi · Document généré depuis le portail opérateur · Page " + index + " / " + total);
        footer.getStyleClass().add("text-subtle");
        ((VBox) page).getChildren().addAll(spacer, footer);
        return page;
    }

    private static PdfWriter.Page render(Region page) throws IOException {
        page.setMinSize(PAGE_W, PAGE_H);
        page.setPrefSize(PAGE_W, PAGE_H);
        page.setMaxSize(PAGE_W, PAGE_H);
        Scene scene = new Scene(page, PAGE_W, PAGE_H);
        scene.getStylesheets().add(OpsExporter.class.getResource(Navigator.STYLESHEET).toExternalForm());
        page.applyCss();
        page.layout();
        SnapshotParameters params = new SnapshotParameters();
        params.setTransform(Transform.scale(SCALE, SCALE));
        WritableImage img = page.snapshot(params, null);
        return new PdfWriter.Page(jpeg(img), (int) img.getWidth(), (int) img.getHeight());
    }

    private static byte[] jpeg(Image image) throws IOException {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        BufferedImage rgb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                rgb.setRGB(x, y, reader.getArgb(x, y) & 0xFFFFFF);
            }
        }
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam p = writer.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(0.9f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(ios);
            writer.write(null, new IIOImage(rgb, null, null), p);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
