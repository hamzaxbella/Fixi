package ma.fixi.view.operator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import ma.fixi.model.ClientType;
import ma.fixi.model.RequestStatus;
import ma.fixi.model.Urgency;
import ma.fixi.view.operator.OpsAnalytics.Kpi;
import ma.fixi.view.operator.OpsAnalytics.Slice;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Filtres, indicateurs et export CSV du portail opérateur (sans JavaFX). */
class OpsAnalyticsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

    private static OpsRecord rec(LocalDate day, String city, RequestStatus status, double amount, int rating) {
        boolean quoted = status != RequestStatus.SENT;
        return new OpsRecord("FX-" + day + "-" + city, day, city, "Plomberie", status, Urgency.NORMAL,
                ClientType.PARTICULIER, amount, quoted ? 1 : 0, quoted ? 2.0 : -1, rating,
                quoted ? "Ahmed El Amine" : "—", quoted, "Sarah Benali");
    }

    @Test
    void datasetIsDeterministicAndCoversTwoYears() {
        List<OpsRecord> a = OpsDataset.generate(TODAY);
        List<OpsRecord> b = OpsDataset.generate(TODAY);
        assertEquals(a, b);
        assertEquals(TODAY, a.get(0).createdAt());
        assertTrue(a.get(a.size() - 1).createdAt().isBefore(TODAY.minusDays(729)));
    }

    @Test
    void rollingPeriodAndPreviousPeriodHaveTheSameLength() {
        OpsFilter f = new OpsFilter();
        f.setPeriod(OpsFilter.Period.LAST_30);
        assertEquals(LocalDate.of(2026, 11, 2), f.start(TODAY));
        assertEquals(30, f.days(TODAY));
        assertEquals(LocalDate.of(2026, 10, 3), f.previousStart(TODAY));
        assertEquals(LocalDate.of(2026, 11, 1), f.previousEnd(TODAY));
    }

    @Test
    void customRangeIsReorderedWhenReversed() {
        OpsFilter f = new OpsFilter();
        f.setCustomRange(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 1));
        assertEquals(OpsFilter.Period.CUSTOM, f.getPeriod());
        assertEquals(LocalDate.of(2026, 11, 1), f.start(TODAY));
        assertEquals(20, f.days(TODAY));
    }

    @Test
    void criteriaCombineAndChipsRemoveThem() {
        OpsFilter f = new OpsFilter();
        f.getCities().add("Rabat");
        f.setMinAmount(500.0);
        OpsRecord match = rec(TODAY, "Rabat", RequestStatus.CLOSED, 800, 5);
        OpsRecord wrongCity = rec(TODAY, "Fès", RequestStatus.CLOSED, 800, 5);
        OpsRecord tooCheap = rec(TODAY, "Rabat", RequestStatus.CLOSED, 300, 5);
        assertTrue(f.matchesCriteria(match));
        assertFalse(f.matchesCriteria(wrongCity));
        assertFalse(f.matchesCriteria(tooCheap));

        assertEquals(2, f.chips().size());
        f.chips().get(0).remove().run();
        assertTrue(f.matchesCriteria(wrongCity));
        f.clearCriteria();
        assertFalse(f.hasCriteria());
    }

    @Test
    void kpisCompareWithPreviousPeriod() {
        OpsFilter f = new OpsFilter();
        f.setPeriod(OpsFilter.Period.LAST_7);
        List<OpsRecord> rows = List.of(
                rec(TODAY, "Rabat", RequestStatus.CLOSED, 1000, 4),
                rec(TODAY.minusDays(1), "Rabat", RequestStatus.SENT, 0, 0),
                rec(TODAY.minusDays(10), "Rabat", RequestStatus.CLOSED, 500, 5));
        OpsAnalytics a = new OpsAnalytics(rows, f, TODAY);
        Kpi requests = a.kpis().get(0);
        Kpi revenue = a.kpis().get(1);
        Kpi conversion = a.kpis().get(2);
        assertEquals(2, requests.value());
        assertEquals(1, requests.previous());
        assertEquals(100.0, requests.delta(), 1e-9);
        assertEquals(1000, revenue.value());
        assertEquals(50.0, conversion.value(), 1e-9);
        assertEquals(-50.0, conversion.delta(), 1e-9); // en points
        assertFalse(conversion.improving());
    }

    @Test
    void funnelStepsNeverGrow() {
        OpsFilter f = new OpsFilter();
        OpsAnalytics a = new OpsAnalytics(OpsDataset.generate(TODAY), f, TODAY);
        List<Slice> steps = a.funnel();
        for (int i = 1; i < steps.size(); i++) {
            assertTrue(steps.get(i).value() <= steps.get(i - 1).value(), steps.get(i).label());
        }
        double statusTotal = a.byStatusGroup().stream().mapToDouble(Slice::value).sum();
        assertEquals(a.records().size(), statusTotal, 1e-9);
    }

    @Test
    void chartBucketsAreCompleteWeeksEndingToday() {
        OpsFilter f = new OpsFilter(); // 90 jours → semaines
        OpsAnalytics a = new OpsAnalytics(OpsDataset.generate(TODAY), f, TODAY);
        OpsAnalytics.TimeSeries ts = a.requestsOverTime();
        assertEquals(OpsAnalytics.Granularity.WEEK, ts.granularity());
        assertEquals(12, ts.labels().size()); // 12 semaines complètes dans 90 jours
        assertTrue(ts.tooltips().get(11).endsWith("1 déc. 2026"));
    }

    @Test
    void csvIsExcelFriendly(@TempDir Path dir) throws Exception {
        OpsFilter f = new OpsFilter();
        f.setPeriod(OpsFilter.Period.LAST_7);
        OpsAnalytics a = new OpsAnalytics(List.of(rec(TODAY, "Rabat", RequestStatus.CLOSED, 1250, 5)), f, TODAY);
        Path file = dir.resolve("x.csv");
        OpsExporter.writeCsv(OpsExporter.Report.INTERVENTIONS, a, file);
        String csv = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("﻿Référence;Date;Ville;"));
        assertTrue(csv.contains(";Rabat;Plomberie;Clôturée;Normale;Particulier;1;1250;2,0;5;Ahmed El Amine;Oui;"));
    }
}
