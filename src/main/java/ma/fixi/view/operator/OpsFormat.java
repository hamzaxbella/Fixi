package ma.fixi.view.operator;

import java.text.NumberFormat;
import java.util.Locale;
import ma.fixi.view.operator.OpsAnalytics.Kpi;
import ma.fixi.view.operator.OpsAnalytics.Unit;

/** Mise en forme française des indicateurs (espaces fines, virgule décimale). */
public final class OpsFormat {

    private static final Locale FR = Locale.FRANCE;

    private OpsFormat() {
    }

    private static String number(double v, int decimals) {
        NumberFormat nf = NumberFormat.getNumberInstance(FR);
        nf.setMinimumFractionDigits(decimals);
        nf.setMaximumFractionDigits(decimals);
        return nf.format(v).replace(' ', ' ').replace(' ', ' ');
    }

    public static String count(double v) {
        return number(v, 0);
    }

    /** 1 284 300 → « 1,28 M MAD » ; 803 200 → « 803,2 k MAD » ; 8 430 → « 8 430 MAD ». */
    public static String madCompact(double v) {
        if (Math.abs(v) >= 1_000_000) {
            return number(v / 1_000_000, 2) + " M MAD";
        }
        if (Math.abs(v) >= 100_000) {
            return number(v / 1_000, 1) + " k MAD";
        }
        return number(v, 0) + " MAD";
    }

    public static String mad(double v) {
        return number(v, 0) + " MAD";
    }

    /** Graduation d'axe courte : 120 000 → « 120 k ». */
    public static String axisMad(double v) {
        if (Math.abs(v) >= 1_000_000) return number(v / 1_000_000, v % 1_000_000 == 0 ? 0 : 1) + " M";
        if (Math.abs(v) >= 1_000) return number(v / 1_000, 0) + " k";
        return number(v, 0);
    }

    public static String percent(double v) {
        return number(v, 1) + " %";
    }

    public static String hours(double v) {
        if (v <= 0) return "—";
        if (v < 1) return number(v * 60, 0) + " min";
        return number(v, 1) + " h";
    }

    public static String rating(double v) {
        return v <= 0 ? "—" : number(v, 2) + " / 5";
    }

    public static String value(Kpi k) {
        return value(k.unit(), k.value());
    }

    public static String value(Unit unit, double v) {
        return switch (unit) {
            case COUNT -> count(v);
            case MAD -> madCompact(v);
            case PERCENT -> percent(v);
            case HOURS -> hours(v);
            case RATING -> rating(v);
        };
    }

    /** « +12,4 % » pour un volume, « +1,8 pt » pour un taux. */
    public static String delta(Kpi k) {
        double d = k.delta();
        String sign = d > 0.05 ? "+" : d < -0.05 ? "−" : "";
        String abs = number(Math.abs(d), 1);
        return sign + abs + (k.unit() == Unit.PERCENT ? " pt" : " %");
    }

    /** Taille de fichier lisible. */
    public static String bytes(long b) {
        if (b >= 1024 * 1024) return number(b / (1024.0 * 1024.0), 1) + " Mo";
        if (b >= 1024) return number(b / 1024.0, 0) + " Ko";
        return b + " o";
    }
}
