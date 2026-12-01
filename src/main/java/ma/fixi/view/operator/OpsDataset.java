package ma.fixi.view.operator;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import ma.fixi.model.ClientType;
import ma.fixi.model.RequestStatus;
import ma.fixi.model.Urgency;

/**
 * Jeu de données de démonstration du portail opérateur (interface seule, aucun appel serveur).
 *
 * <p>Les lignes sont générées avec une graine fixe : les mêmes chiffres s'affichent à chaque lancement
 * pour une même date de référence. Les volumes suivent une tendance de croissance, une baisse le
 * week-end et un pic de climatisation l'été, pour que les graphiques ressemblent à une vraie activité.</p>
 */
public final class OpsDataset {

    /**
     * Nombre de jours d'historique générés : deux années complètes et quelques jours, pour que la
     * période « 12 mois » ait toujours une période précédente complète à laquelle se comparer.
     */
    public static final int HISTORY_DAYS = 2 * 365 + 10;

    public static final List<String> CITIES = List.of(
            "Casablanca", "Rabat", "Marrakech", "Tanger", "Fès", "Salé", "Agadir", "Témara");
    private static final double[] CITY_WEIGHTS = {30, 18, 12, 10, 9, 8, 7, 6};

    public static final List<String> TRADES = List.of(
            "Plomberie", "Électricité", "Climatisation", "Peinture", "Bricolage", "Menuiserie", "Serrurerie",
            "Informatique");
    private static final double[] TRADE_WEIGHTS = {24, 19, 12, 11, 10, 9, 8, 7};
    private static final double[] TRADE_BASE_PRICE = {420, 520, 900, 1600, 350, 1300, 380, 300};

    private static final String[] FIRST_NAMES = {"Ahmed", "Youssef", "Hicham", "Karim", "Omar", "Rachid", "Said",
            "Mehdi", "Anas", "Hamza", "Ilyas", "Nabil", "Driss", "Amine", "Khalid", "Soufiane", "Zakaria", "Imane",
            "Salma", "Nadia"};
    private static final String[] LAST_NAMES = {"El Amine", "Tazi", "Bennani", "Alaoui", "Chraibi", "Idrissi",
            "Kadiri", "Lahlou", "Berrada", "Ouazzani", "Benjelloun", "Fassi", "Naciri", "Sqalli", "Mansouri",
            "Haddad", "Ziani", "Amrani"};
    private static final String[] CLIENTS = {"Sarah Benali", "Leila Mansouri", "Youssef Kadiri", "Nabil Haddad",
            "Résidence Al Andalous", "Résidence Les Orangers", "Fatima Zahra Idrissi", "Mounir Berrada",
            "Syndic Anfa Park", "Kenza Lahlou", "Omar Chraibi", "Résidence Hay Riad", "Houda Ziani", "Adil Naciri"};

    private record ArtisanSeed(String name, int trade, int city, boolean verified) {
    }

    private OpsDataset() {
    }

    /** Génère l'historique jusqu'à {@code today} inclus, du plus récent au plus ancien. */
    public static List<OpsRecord> generate(LocalDate today) {
        Random rnd = new Random(20261201L);
        List<ArtisanSeed> artisans = artisans(rnd);
        List<OpsRecord> out = new ArrayList<>(5000);
        LocalDate start = today.minusDays(HISTORY_DAYS - 1);
        int seq = 0;
        for (LocalDate day = start; !day.isAfter(today); day = day.plusDays(1)) {
            double progress = ChronoUnit.DAYS.between(start, day) / (double) HISTORY_DAYS;
            double base = 4.5 + 9.0 * progress;                       // croissance de la plateforme
            if (day.getDayOfWeek() == DayOfWeek.SUNDAY) base *= 0.55;
            else if (day.getDayOfWeek() == DayOfWeek.SATURDAY) base *= 0.8;
            int count = Math.max(0, (int) Math.round(base + rnd.nextGaussian() * 1.6));
            for (int i = 0; i < count; i++) {
                out.add(record(rnd, artisans, day, today, ++seq, progress));
            }
        }
        Collections.reverse(out);
        return List.copyOf(out);
    }

    private static List<ArtisanSeed> artisans(Random rnd) {
        List<ArtisanSeed> list = new ArrayList<>();
        for (int t = 0; t < TRADES.size(); t++) {
            int n = 4 + (int) Math.round(TRADE_WEIGHTS[t] / 4.0);
            for (int i = 0; i < n; i++) {
                String name = FIRST_NAMES[rnd.nextInt(FIRST_NAMES.length)] + " " + LAST_NAMES[rnd.nextInt(LAST_NAMES.length)];
                list.add(new ArtisanSeed(name, t, pick(rnd, CITY_WEIGHTS), rnd.nextDouble() < 0.72));
            }
        }
        return list;
    }

    private static OpsRecord record(Random rnd, List<ArtisanSeed> artisans, LocalDate day, LocalDate today, int seq,
                                    double progress) {
        double[] tradeWeights = TRADE_WEIGHTS.clone();
        int month = day.getMonthValue();
        if (month >= 6 && month <= 9) tradeWeights[2] *= 2.6;       // climatisation l'été
        if (month == 12 || month <= 2) tradeWeights[1] *= 1.3;      // électricité l'hiver
        int trade = pick(rnd, tradeWeights);
        int city = pick(rnd, CITY_WEIGHTS);
        Urgency urgency = rnd.nextDouble() < 0.22 ? Urgency.URGENT : Urgency.NORMAL;
        ClientType clientType = rnd.nextDouble() < 0.17 ? ClientType.SYNDIC : ClientType.PARTICULIER;
        long age = ChronoUnit.DAYS.between(day, today);

        RequestStatus status = status(rnd, age);
        int quotes = switch (status) {
            case SENT -> 0;
            case EXPIRED -> rnd.nextDouble() < 0.7 ? 0 : 1;
            case CANCELLED -> rnd.nextInt(3);
            default -> 1 + rnd.nextInt(clientType == ClientType.SYNDIC ? 5 : 4);
        };
        boolean won = status.getTimelineStep() >= 2 || status == RequestStatus.DISPUTED;
        double amount = 0;
        if (won) {
            double price = TRADE_BASE_PRICE[trade] * Math.exp(rnd.nextGaussian() * 0.45);
            if (clientType == ClientType.SYNDIC) price *= 2.4;
            if (urgency == Urgency.URGENT) price *= 1.15;
            amount = Math.round(price / 10.0) * 10.0;
        }
        double response = -1;
        if (quotes > 0) {
            double median = (urgency == Urgency.URGENT ? 1.6 : 4.2) * (1.25 - 0.45 * progress); // s'améliore
            response = Math.max(0.2, Math.round(median * Math.exp(rnd.nextGaussian() * 0.55) * 10) / 10.0);
        }
        int rating = 0;
        if (status == RequestStatus.CLOSED) {
            double r = rnd.nextDouble();
            rating = r < 0.62 ? 5 : r < 0.88 ? 4 : r < 0.96 ? 3 : r < 0.99 ? 2 : 1;
        }

        String artisan = "—";
        boolean verified = false;
        if (quotes > 0) {
            List<ArtisanSeed> sameTrade = artisans.stream().filter(a -> a.trade() == trade).toList();
            List<ArtisanSeed> local = sameTrade.stream().filter(a -> a.city() == city).toList();
            List<ArtisanSeed> pool = local.isEmpty() ? sameTrade : local;
            ArtisanSeed a = pool.get(rnd.nextInt(pool.size()));
            artisan = a.name();
            verified = a.verified();
        }
        String client = CLIENTS[rnd.nextInt(CLIENTS.length)];
        String reference = String.format("FX-%02d%02d-%05d", day.getYear() % 100, day.getMonthValue(), seq);
        return new OpsRecord(reference, day, CITIES.get(city), TRADES.get(trade), status, urgency, clientType,
                amount, quotes, response, rating, artisan, verified, client);
    }

    /** Statut selon l'âge de la demande : les plus récentes sont encore en cours. */
    private static RequestStatus status(Random rnd, long age) {
        double r = rnd.nextDouble();
        if (age <= 2) {
            return r < 0.55 ? RequestStatus.SENT : r < 0.85 ? RequestStatus.QUOTE_RECEIVED : RequestStatus.QUOTE_ACCEPTED;
        }
        if (age <= 10) {
            if (r < 0.10) return RequestStatus.QUOTE_RECEIVED;
            if (r < 0.22) return RequestStatus.QUOTE_ACCEPTED;
            if (r < 0.40) return RequestStatus.SCHEDULED;
            if (r < 0.55) return RequestStatus.IN_PROGRESS;
            if (r < 0.68) return RequestStatus.DONE_BY_ARTISAN;
            if (r < 0.80) return RequestStatus.VALIDATED;
            if (r < 0.88) return RequestStatus.CLOSED;
            if (r < 0.95) return RequestStatus.CANCELLED;
            return RequestStatus.EXPIRED;
        }
        if (r < 0.58) return RequestStatus.CLOSED;
        if (r < 0.74) return RequestStatus.VALIDATED;
        if (r < 0.85) return RequestStatus.EXPIRED;
        if (r < 0.95) return RequestStatus.CANCELLED;
        if (r < 0.975) return RequestStatus.DISPUTED;
        return RequestStatus.DONE_BY_ARTISAN;
    }

    private static int pick(Random rnd, double[] weights) {
        double total = 0;
        for (double w : weights) total += w;
        double x = rnd.nextDouble() * total;
        for (int i = 0; i < weights.length; i++) {
            x -= weights[i];
            if (x < 0) return i;
        }
        return weights.length - 1;
    }
}
