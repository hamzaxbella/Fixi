package ma.fixi.view.operator;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import ma.fixi.model.ClientType;
import ma.fixi.model.RequestStatus;
import ma.fixi.model.Urgency;
import ma.fixi.util.Formats;

/**
 * Critères du portail opérateur : une période et des filtres avancés.
 * Un ensemble vide signifie « tous ». Les pages partagent la même instance via {@link OpsState}.
 */
public final class OpsFilter {

    /** Périodes proposées. Les périodes glissantes se terminent aujourd'hui inclus. */
    public enum Period {
        LAST_7("7 jours", 7),
        LAST_30("30 jours", 30),
        LAST_90("90 jours", 90),
        LAST_365("12 mois", 365),
        CUSTOM("Personnalisée", 0);

        private final String label;
        private final int days;

        Period(String label, int days) {
            this.label = label;
            this.days = days;
        }

        public String getLabel() {
            return label;
        }

        public int getDays() {
            return days;
        }
    }

    /** Un critère actif, affiché comme une pastille que l'on peut retirer. */
    public record Chip(String label, Runnable remove) {
    }

    private Period period = Period.LAST_90;
    private LocalDate customFrom;
    private LocalDate customTo;
    private final Set<String> cities = new LinkedHashSet<>();
    private final Set<String> trades = new LinkedHashSet<>();
    private final Set<RequestStatus> statuses = EnumSet.noneOf(RequestStatus.class);
    private final Set<Urgency> urgencies = EnumSet.noneOf(Urgency.class);
    private final Set<ClientType> clientTypes = EnumSet.noneOf(ClientType.class);
    private Double minAmount;
    private Double maxAmount;
    private int minRating;
    private boolean verifiedOnly;
    private String query = "";

    public OpsFilter copy() {
        OpsFilter c = new OpsFilter();
        c.period = period;
        c.customFrom = customFrom;
        c.customTo = customTo;
        c.cities.addAll(cities);
        c.trades.addAll(trades);
        c.statuses.addAll(statuses);
        c.urgencies.addAll(urgencies);
        c.clientTypes.addAll(clientTypes);
        c.minAmount = minAmount;
        c.maxAmount = maxAmount;
        c.minRating = minRating;
        c.verifiedOnly = verifiedOnly;
        c.query = query;
        return c;
    }

    /** Remet tous les critères à zéro, en gardant la période. */
    public void clearCriteria() {
        cities.clear();
        trades.clear();
        statuses.clear();
        urgencies.clear();
        clientTypes.clear();
        minAmount = null;
        maxAmount = null;
        minRating = 0;
        verifiedOnly = false;
        query = "";
    }

    // ---------- Période ----------

    public LocalDate start(LocalDate today) {
        if (period == Period.CUSTOM) {
            return customFrom != null ? customFrom : today.minusDays(29);
        }
        return today.minusDays(period.getDays() - 1L);
    }

    public LocalDate end(LocalDate today) {
        if (period == Period.CUSTOM) {
            return customTo != null ? customTo : today;
        }
        return today;
    }

    /** Nombre de jours couverts, bornes incluses. */
    public long days(LocalDate today) {
        return ChronoUnit.DAYS.between(start(today), end(today)) + 1;
    }

    /** Période précédente de même durée, juste avant (pour les variations). */
    public LocalDate previousStart(LocalDate today) {
        return start(today).minusDays(days(today));
    }

    public LocalDate previousEnd(LocalDate today) {
        return start(today).minusDays(1);
    }

    public String periodLabel(LocalDate today) {
        return Formats.date(start(today)) + " – " + Formats.date(end(today));
    }

    // ---------- Correspondance ----------

    /** Tous les critères sauf la période. */
    public boolean matchesCriteria(OpsRecord r) {
        if (!cities.isEmpty() && !cities.contains(r.city())) return false;
        if (!trades.isEmpty() && !trades.contains(r.trade())) return false;
        if (!statuses.isEmpty() && !statuses.contains(r.status())) return false;
        if (!urgencies.isEmpty() && !urgencies.contains(r.urgency())) return false;
        if (!clientTypes.isEmpty() && !clientTypes.contains(r.clientType())) return false;
        if (minAmount != null && r.amount() < minAmount) return false;
        if (maxAmount != null && r.amount() > maxAmount) return false;
        if (minRating > 0 && r.rating() < minRating) return false;
        if (verifiedOnly && !r.artisanVerified()) return false;
        if (!query.isBlank()) {
            String q = query.trim().toLowerCase(Locale.ROOT);
            return r.reference().toLowerCase(Locale.ROOT).contains(q)
                    || r.artisan().toLowerCase(Locale.ROOT).contains(q)
                    || r.client().toLowerCase(Locale.ROOT).contains(q);
        }
        return true;
    }

    public boolean inPeriod(OpsRecord r, LocalDate today) {
        return !r.createdAt().isBefore(start(today)) && !r.createdAt().isAfter(end(today));
    }

    public boolean inPreviousPeriod(OpsRecord r, LocalDate today) {
        return !r.createdAt().isBefore(previousStart(today)) && !r.createdAt().isAfter(previousEnd(today));
    }

    // ---------- Pastilles des critères actifs ----------

    /**
     * Critères actifs hors période, ville unique et métier unique de la barre rapide.
     * Sert au compteur du bouton « Filtres avancés ».
     */
    public int advancedCount() {
        int n = statuses.size() + urgencies.size() + clientTypes.size();
        if (cities.size() > 1) n += cities.size();
        if (trades.size() > 1) n += trades.size();
        if (minAmount != null) n++;
        if (maxAmount != null) n++;
        if (minRating > 0) n++;
        if (verifiedOnly) n++;
        if (!query.isBlank()) n++;
        return n;
    }

    public boolean hasCriteria() {
        return !chips().isEmpty();
    }

    public List<Chip> chips() {
        List<Chip> list = new ArrayList<>();
        for (String c : List.copyOf(cities)) list.add(new Chip(c, () -> cities.remove(c)));
        for (String t : List.copyOf(trades)) list.add(new Chip(t, () -> trades.remove(t)));
        for (RequestStatus s : List.copyOf(statuses)) list.add(new Chip(s.getLabel(), () -> statuses.remove(s)));
        for (Urgency u : List.copyOf(urgencies)) list.add(new Chip("Urgence : " + u.getLabel(), () -> urgencies.remove(u)));
        for (ClientType t : List.copyOf(clientTypes)) list.add(new Chip(t.getLabel(), () -> clientTypes.remove(t)));
        if (minAmount != null) list.add(new Chip("Montant ≥ " + Formats.mad(java.math.BigDecimal.valueOf(minAmount)), () -> minAmount = null));
        if (maxAmount != null) list.add(new Chip("Montant ≤ " + Formats.mad(java.math.BigDecimal.valueOf(maxAmount)), () -> maxAmount = null));
        if (minRating > 0) list.add(new Chip("Note ≥ " + minRating + " ★", () -> minRating = 0));
        if (verifiedOnly) list.add(new Chip("Artisans vérifiés", () -> verifiedOnly = false));
        if (!query.isBlank()) list.add(new Chip("« " + query.trim() + " »", () -> query = ""));
        return list;
    }

    // ---------- Accesseurs ----------

    public Period getPeriod() {
        return period;
    }

    public void setPeriod(Period period) {
        this.period = period;
    }

    public LocalDate getCustomFrom() {
        return customFrom;
    }

    public LocalDate getCustomTo() {
        return customTo;
    }

    /** Passe en période personnalisée ; les bornes sont remises dans l'ordre si besoin. */
    public void setCustomRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            LocalDate tmp = from;
            from = to;
            to = tmp;
        }
        this.customFrom = from;
        this.customTo = to;
        this.period = Period.CUSTOM;
    }

    public Set<String> getCities() {
        return cities;
    }

    public Set<String> getTrades() {
        return trades;
    }

    public Set<RequestStatus> getStatuses() {
        return statuses;
    }

    public Set<Urgency> getUrgencies() {
        return urgencies;
    }

    public Set<ClientType> getClientTypes() {
        return clientTypes;
    }

    public Double getMinAmount() {
        return minAmount;
    }

    public void setMinAmount(Double minAmount) {
        this.minAmount = minAmount;
    }

    public Double getMaxAmount() {
        return maxAmount;
    }

    public void setMaxAmount(Double maxAmount) {
        this.maxAmount = maxAmount;
    }

    public int getMinRating() {
        return minRating;
    }

    public void setMinRating(int minRating) {
        this.minRating = Math.max(0, Math.min(5, minRating));
    }

    public boolean isVerifiedOnly() {
        return verifiedOnly;
    }

    public void setVerifiedOnly(boolean verifiedOnly) {
        this.verifiedOnly = verifiedOnly;
    }

    public String getQuery() {
        return query;
    }

    public void setQuery(String query) {
        this.query = query == null ? "" : query;
    }
}
