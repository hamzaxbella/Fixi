package ma.fixi.view.operator;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import ma.fixi.model.RequestStatus;

/**
 * Calculs des indicateurs du portail opérateur à partir des lignes filtrées.
 * Classe sans JavaFX : testable unitairement et réutilisée par les exports.
 */
public final class OpsAnalytics {

    private static final Locale FR = Locale.FRANCE;

    /** Pas de temps des courbes, choisi selon la durée de la période. */
    public enum Granularity {
        DAY, WEEK, MONTH;

        public static Granularity forDays(long days) {
            return days <= 31 ? DAY : days <= 120 ? WEEK : MONTH;
        }

        public String getLabel() {
            return switch (this) {
                case DAY -> "par jour";
                case WEEK -> "par semaine";
                case MONTH -> "par mois";
            };
        }
    }

    /** Un indicateur clé, comparé à la période précédente. */
    public record Kpi(String key, String label, double value, double previous, boolean higherIsBetter,
                      Unit unit, double[] trend) {

        /** Variation : en % relatif pour les volumes, en points pour les taux. */
        public double delta() {
            if (unit == Unit.PERCENT) {
                return value - previous;
            }
            return previous == 0 ? 0 : (value - previous) / previous * 100.0;
        }

        /** Vrai si l'évolution va dans le bon sens. */
        public boolean improving() {
            return higherIsBetter ? delta() >= 0 : delta() <= 0;
        }
    }

    public enum Unit { COUNT, MAD, PERCENT, HOURS, RATING }

    /** Une catégorie et sa valeur (métier, ville, groupe de statuts…). */
    public record Slice(String label, double value) {
    }

    /** Série temporelle : libellés de l'axe et une ou plusieurs séries de même longueur. */
    public record TimeSeries(Granularity granularity, List<String> labels, List<String> tooltips,
                             Map<String, double[]> series) {
    }

    /** Ligne du tableau « Performance par ville ». */
    public record CityRow(String city, int requests, double revenue, double conversion, double avgResponse,
                          double avgRating) {
    }

    /** Ligne du classement des artisans (export). */
    public record ArtisanRow(String artisan, String trade, String city, boolean verified, int jobs, double revenue,
                             double avgRating, double avgResponse) {
    }

    /** Groupes de statuts montrés dans la répartition (au plus 5, voir la règle « partie d'un tout »). */
    public static final List<String> STATUS_GROUPS = List.of(
            "Terminées", "En cours", "En attente de devis", "Expirées ou annulées", "Litiges");

    private final List<OpsRecord> current;
    private final List<OpsRecord> previous;
    private final LocalDate start;
    private final LocalDate end;

    public OpsAnalytics(List<OpsRecord> all, OpsFilter filter, LocalDate today) {
        this.start = filter.start(today);
        this.end = filter.end(today);
        List<OpsRecord> cur = new ArrayList<>();
        List<OpsRecord> prev = new ArrayList<>();
        for (OpsRecord r : all) {
            if (!filter.matchesCriteria(r)) continue;
            if (filter.inPeriod(r, today)) cur.add(r);
            else if (filter.inPreviousPeriod(r, today)) prev.add(r);
        }
        this.current = List.copyOf(cur);
        this.previous = List.copyOf(prev);
    }

    public List<OpsRecord> records() {
        return current;
    }

    public LocalDate start() {
        return start;
    }

    public LocalDate end() {
        return end;
    }

    // ---------- Indicateurs clés ----------

    public List<Kpi> kpis() {
        return List.of(
                kpi("requests", "Demandes reçues", true, Unit.COUNT, rs -> rs.size()),
                kpi("revenue", "Volume d'affaires", true, Unit.MAD, OpsAnalytics::revenue),
                kpi("conversion", "Taux de conversion", true, Unit.PERCENT, OpsAnalytics::conversion),
                kpi("response", "Délai de 1re réponse", false, Unit.HOURS, OpsAnalytics::avgResponse),
                kpi("rating", "Satisfaction client", true, Unit.RATING, OpsAnalytics::avgRating),
                kpi("disputes", "Taux de litige", false, Unit.PERCENT, OpsAnalytics::disputeRate));
    }

    private Kpi kpi(String key, String label, boolean higherIsBetter, Unit unit, ToDoubleFunction<List<OpsRecord>> f) {
        List<List<OpsRecord>> buckets = bucketed(current, sparkGranularity());
        double[] trend = new double[buckets.size()];
        for (int i = 0; i < trend.length; i++) {
            trend[i] = f.applyAsDouble(buckets.get(i));
        }
        return new Kpi(key, label, f.applyAsDouble(current), f.applyAsDouble(previous), higherIsBetter, unit, trend);
    }

    private Granularity sparkGranularity() {
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        return days <= 14 ? Granularity.DAY : days <= 120 ? Granularity.WEEK : Granularity.MONTH;
    }

    static double revenue(List<OpsRecord> rs) {
        return rs.stream().mapToDouble(OpsRecord::amount).sum();
    }

    static double conversion(List<OpsRecord> rs) {
        return rs.isEmpty() ? 0 : rs.stream().filter(OpsRecord::isWon).count() * 100.0 / rs.size();
    }

    static double avgResponse(List<OpsRecord> rs) {
        return rs.stream().filter(OpsRecord::hasQuote).mapToDouble(OpsRecord::firstResponseHours).average().orElse(0);
    }

    static double avgRating(List<OpsRecord> rs) {
        return rs.stream().filter(OpsRecord::isRated).mapToInt(OpsRecord::rating).average().orElse(0);
    }

    static double disputeRate(List<OpsRecord> rs) {
        return rs.isEmpty() ? 0 : rs.stream().filter(OpsRecord::isDisputed).count() * 100.0 / rs.size();
    }

    // ---------- Séries temporelles ----------

    /** Demandes reçues et demandes abouties (terminées) par pas de temps. */
    public TimeSeries requestsOverTime() {
        Granularity g = Granularity.forDays(ChronoUnit.DAYS.between(start, end) + 1);
        List<List<OpsRecord>> buckets = bucketed(current, g);
        double[] created = new double[buckets.size()];
        double[] finished = new double[buckets.size()];
        for (int i = 0; i < buckets.size(); i++) {
            created[i] = buckets.get(i).size();
            finished[i] = buckets.get(i).stream().filter(OpsRecord::isFinished).count();
        }
        Map<String, double[]> series = new LinkedHashMap<>();
        series.put("Demandes reçues", created);
        series.put("Demandes terminées", finished);
        return new TimeSeries(g, axisLabels(g), tooltipLabels(g), series);
    }

    /** Volume d'affaires (devis acceptés) par pas de temps. */
    public TimeSeries revenueOverTime() {
        Granularity g = Granularity.forDays(ChronoUnit.DAYS.between(start, end) + 1);
        List<List<OpsRecord>> buckets = bucketed(current, g);
        double[] values = new double[buckets.size()];
        for (int i = 0; i < buckets.size(); i++) {
            values[i] = revenue(buckets.get(i));
        }
        Map<String, double[]> series = new LinkedHashMap<>();
        series.put("Volume d'affaires", values);
        return new TimeSeries(g, axisLabels(g), tooltipLabels(g), series);
    }

    /** Une fenêtre de temps [début, fin], bornes incluses. */
    private record Bucket(LocalDate start, LocalDate end) {
    }

    /**
     * Fenêtres complètes comptées à rebours depuis la fin de la période (jour, 7 jours ou mois).
     * Une fenêtre incomplète au début est écartée du graphique : elle ferait croire à une chute
     * d'activité. Les indicateurs clés, eux, couvrent toujours toute la période.
     */
    private List<Bucket> buckets(Granularity g) {
        List<Bucket> list = new ArrayList<>();
        LocalDate bEnd = end;
        while (true) {
            LocalDate bStart = switch (g) {
                case DAY -> bEnd;
                case WEEK -> bEnd.minusDays(6);
                case MONTH -> bEnd.minusMonths(1).plusDays(1);
            };
            if (bStart.isBefore(start)) {
                break;
            }
            list.add(0, new Bucket(bStart, bEnd));
            bEnd = bStart.minusDays(1);
        }
        if (list.isEmpty()) {
            list.add(new Bucket(start, end));
        }
        return list;
    }

    private List<List<OpsRecord>> bucketed(List<OpsRecord> rs, Granularity g) {
        List<Bucket> bs = buckets(g);
        List<List<OpsRecord>> out = new ArrayList<>();
        for (int i = 0; i < bs.size(); i++) out.add(new ArrayList<>());
        for (OpsRecord r : rs) {
            for (int i = 0; i < bs.size(); i++) {
                Bucket b = bs.get(i);
                if (!r.createdAt().isBefore(b.start()) && !r.createdAt().isAfter(b.end())) {
                    out.get(i).add(r);
                    break;
                }
            }
        }
        return out;
    }

    /** Début de la première fenêtre affichée (les jours antérieurs ne sont pas tracés). */
    public LocalDate chartStart(Granularity g) {
        return buckets(g).get(0).start();
    }

    private List<String> axisLabels(Granularity g) {
        DateTimeFormatter f = switch (g) {
            case DAY, WEEK -> DateTimeFormatter.ofPattern("d MMM", FR);
            case MONTH -> DateTimeFormatter.ofPattern("MMM yy", FR);
        };
        return buckets(g).stream().map(b -> f.format(g == Granularity.MONTH ? b.end() : b.start())).toList();
    }

    private List<String> tooltipLabels(Granularity g) {
        DateTimeFormatter day = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", FR);
        DateTimeFormatter shortDay = DateTimeFormatter.ofPattern("d MMM yyyy", FR);
        return buckets(g).stream().map(b -> g == Granularity.DAY ? capitalize(day.format(b.start()))
                : "Du " + shortDay.format(b.start()) + " au " + shortDay.format(b.end())).toList();
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(FR) + s.substring(1);
    }

    // ---------- Répartitions ----------

    public static String statusGroup(RequestStatus s) {
        return switch (s) {
            case VALIDATED, CLOSED -> "Terminées";
            case QUOTE_ACCEPTED, SCHEDULED, IN_PROGRESS, DONE_BY_ARTISAN -> "En cours";
            case SENT, QUOTE_RECEIVED -> "En attente de devis";
            case EXPIRED, CANCELLED -> "Expirées ou annulées";
            case DISPUTED -> "Litiges";
        };
    }

    public List<Slice> byStatusGroup() {
        Map<String, Double> map = new LinkedHashMap<>();
        STATUS_GROUPS.forEach(g -> map.put(g, 0.0));
        current.forEach(r -> map.merge(statusGroup(r.status()), 1.0, Double::sum));
        return map.entrySet().stream().map(e -> new Slice(e.getKey(), e.getValue())).toList();
    }

    /** Demandes par métier, du plus demandé au moins demandé. */
    public List<Slice> byTrade() {
        Map<String, Double> map = new LinkedHashMap<>();
        current.forEach(r -> map.merge(r.trade(), 1.0, Double::sum));
        return map.entrySet().stream().map(e -> new Slice(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingDouble(Slice::value).reversed()).toList();
    }

    public List<CityRow> byCity() {
        Map<String, List<OpsRecord>> map = new LinkedHashMap<>();
        current.forEach(r -> map.computeIfAbsent(r.city(), k -> new ArrayList<>()).add(r));
        return map.entrySet().stream()
                .map(e -> new CityRow(e.getKey(), e.getValue().size(), revenue(e.getValue()), conversion(e.getValue()),
                        avgResponse(e.getValue()), avgRating(e.getValue())))
                .sorted(Comparator.comparingInt(CityRow::requests).reversed()).toList();
    }

    public List<ArtisanRow> byArtisan() {
        Map<String, List<OpsRecord>> map = new LinkedHashMap<>();
        current.stream().filter(OpsRecord::isWon)
                .forEach(r -> map.computeIfAbsent(r.artisan() + "|" + r.trade(), k -> new ArrayList<>()).add(r));
        return map.values().stream().map(rs -> {
            OpsRecord first = rs.get(0);
            return new ArtisanRow(first.artisan(), first.trade(), first.city(), first.artisanVerified(), rs.size(),
                    revenue(rs), avgRating(rs), avgResponse(rs));
        }).sorted(Comparator.comparingDouble(ArtisanRow::revenue).reversed()).toList();
    }

    /** Étapes de l'entonnoir : chaque étape est un sous-ensemble de la précédente. */
    public List<Slice> funnel() {
        long all = current.size();
        long quoted = current.stream().filter(OpsRecord::hasQuote).count();
        long won = current.stream().filter(OpsRecord::isWon).count();
        long done = current.stream().filter(OpsRecord::isFinished).count();
        long rated = current.stream().filter(OpsRecord::isRated).count();
        return List.of(new Slice("Demandes reçues", all), new Slice("Devis reçus", quoted),
                new Slice("Devis acceptés", won), new Slice("Travaux terminés", done),
                new Slice("Évaluées par le client", rated));
    }
}
