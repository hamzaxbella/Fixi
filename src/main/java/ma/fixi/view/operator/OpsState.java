package ma.fixi.view.operator;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * État partagé par les pages du portail opérateur pendant la session :
 * jeu de données, filtre courant et historique des exports.
 * Changer de page conserve donc les filtres choisis.
 */
public final class OpsState {

    /** Un document généré pendant la session. */
    public record ExportEntry(String fileName, String report, String format, int rows, long bytes,
                              LocalDateTime createdAt, Path path) {
    }

    private static List<OpsRecord> records;
    private static LocalDate today;
    private static OpsFilter filter = new OpsFilter();
    private static final List<ExportEntry> exports = new ArrayList<>();

    private OpsState() {
    }

    /** Date de référence des périodes glissantes (aujourd'hui). */
    public static LocalDate today() {
        if (today == null) {
            today = LocalDate.now();
        }
        return today;
    }

    public static synchronized List<OpsRecord> records() {
        if (records == null) {
            records = OpsDataset.generate(today());
        }
        return records;
    }

    public static OpsFilter filter() {
        return filter;
    }

    public static void setFilter(OpsFilter newFilter) {
        filter = newFilter;
    }

    public static OpsAnalytics analytics() {
        return new OpsAnalytics(records(), filter, today());
    }

    public static List<ExportEntry> exports() {
        return List.copyOf(exports);
    }

    public static void addExport(ExportEntry entry) {
        exports.add(0, entry);
    }

    /** Repart d'un état neuf (changement d'utilisateur, captures d'écran). */
    public static void reset() {
        filter = new OpsFilter();
        exports.clear();
    }
}
