package ma.fixi.dev;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.util.Duration;
import javax.imageio.ImageIO;
import ma.fixi.service.Services;
import ma.fixi.service.mock.MockStore;
import ma.fixi.view.Navigator;
import ma.fixi.view.Route;

/**
 * Outil de développement : parcourt tous les écrans et enregistre une capture PNG de chacun,
 * puis ferme l'application. Utile pour vérifier l'interface sans cliquer partout.
 *
 * <p>Lancement : {@code FIXI_SCREENSHOTS=/chemin/dossier mvn javafx:run}. Avec {@code FIXI_SVG=1}, chaque écran
 * est aussi exporté en SVG vectoriel ({@link SvgExporter}) pour l'import éditable dans Figma.</p>
 */
public class ScreenshotTour {

    private record Step(String name, Runnable action) {
    }

    private final Scene scene;
    private final Path outputDir;
    private final List<Step> steps = new ArrayList<>();
    private int index;

    public ScreenshotTour(Scene scene, Path outputDir) {
        this.scene = scene;
        this.outputDir = outputDir;
        steps.add(new Step("01-login", () -> { }));
        steps.add(new Step("02-register", Navigator::showRegister));
        steps.add(new Step("02b-register-errors", () -> click("Créer mon compte")));
        steps.add(new Step("03-client-home", () -> login("client@fixi.ma")));
        steps.add(new Step("04-search", () -> Navigator.goTo(Route.SEARCH)));
        steps.add(new Step("05-artisan-profile", () -> Navigator.goTo(Route.ARTISAN_PROFILE, MockStore.ARTISAN_ID)));
        steps.add(new Step("06-requests", () -> Navigator.goTo(Route.REQUESTS)));
        steps.add(new Step("06b-request-to-validate", () -> openRequest("Fuite d'eau sous l'évier")));
        steps.add(new Step("06c-confirm-dialog", () -> click("Confirmer la fin des travaux")));
        steps.add(new Step("07-new-request", () -> Navigator.goTo(Route.NEW_REQUEST)));
        steps.add(new Step("07b-new-request-errors", () -> click("Envoyer la demande")));
        steps.add(new Step("08-messages", () -> Navigator.goTo(Route.MESSAGES)));
        steps.add(new Step("09-profile", () -> Navigator.goTo(Route.PROFILE)));
        steps.add(new Step("10-artisan-dashboard", () -> login("artisan@fixi.ma")));
        steps.add(new Step("11-artisan-requests", () -> Navigator.goTo(Route.ARTISAN_REQUESTS)));
        steps.add(new Step("12-agenda-placeholder", () -> Navigator.goTo(Route.AGENDA)));
        steps.add(new Step("13-admin-trades", () -> login("admin@fixi.ma")));
        steps.add(new Step("13b-admin-edit", () -> {
            @SuppressWarnings("unchecked")
            javafx.scene.control.TableView<Object> table =
                    (javafx.scene.control.TableView<Object>) scene.getRoot().lookup(".table-view");
            table.getSelectionModel().select(5);
        }));

        // Portail opérateur (interface seule)
        steps.add(new Step("14-operator-overview", () -> {
            ma.fixi.view.operator.OpsState.reset();
            ma.fixi.view.operator.OpsUi.forceExportDir(outputDir.resolve("exports"));
            login("operateur@fixi.ma");
        }));
        steps.add(new Step("14b-operator-overview-middle", () -> scrollPage(0.55)));
        steps.add(new Step("14c-operator-overview-bottom", () -> scrollPage(1.0)));
        steps.add(new Step("14d-operator-chart-hover", () -> {
            scrollPage(0.38);
            var chart = (ma.fixi.view.chart.LineChartView) scene.getRoot().lookup(".viz-chart");
            chart.previewHover(9);
        }));
        steps.add(new Step("14e-operator-advanced-filters", () -> {
            Navigator.goTo(Route.OPS_OVERVIEW);
            Platform.runLater(() -> click("Filtres avancés"));
        }));
        steps.add(new Step("14f-operator-overview-filtered", () -> {
            var f = ma.fixi.view.operator.OpsState.filter();
            f.setPeriod(ma.fixi.view.operator.OpsFilter.Period.LAST_365);
            f.getCities().addAll(java.util.List.of("Casablanca", "Rabat"));
            f.getUrgencies().add(ma.fixi.model.Urgency.URGENT);
            f.setVerifiedOnly(true);
            Navigator.goTo(Route.OPS_OVERVIEW);
        }));
        steps.add(new Step("15-operator-activity", () -> Navigator.goTo(Route.OPS_ACTIVITY)));
        steps.add(new Step("15b-operator-activity-detail", () -> {
            // Double-clic sur la première ligne du tableau.
            var row = scene.getRoot().lookupAll(".table-row-cell").stream()
                    .map(n -> (javafx.scene.control.TableRow<?>) n)
                    .filter(r -> r.getItem() instanceof ma.fixi.view.operator.OpsRecord)
                    .findFirst().orElseThrow();
            row.fireEvent(new javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED,
                    10, 10, 10, 10, javafx.scene.input.MouseButton.PRIMARY, 2,
                    false, false, false, false, true, false, false, true, false, false, null));
        }));
        steps.add(new Step("16-operator-exports", () -> {
            ma.fixi.view.operator.OpsState.setFilter(new ma.fixi.view.operator.OpsFilter());
            Navigator.goTo(Route.OPS_EXPORTS);
        }));
        steps.add(new Step("16b-operator-exports-history", () -> {
            for (var r : ma.fixi.view.operator.OpsExporter.Report.values()) {
                for (var f : ma.fixi.view.operator.OpsExporter.Format.values()) {
                    ma.fixi.view.operator.OpsUi.export(scene.getRoot(), r, f, null);
                }
            }
            Navigator.goTo(Route.OPS_EXPORTS);
            ma.fixi.view.component.Toast.success(scene.getRoot(), "8 documents générés dans le dossier d'export.");
        }));
        steps.add(new Step("16c-operator-exports-history-list", () -> scrollPage(1.0)));
        steps.add(new Step("17-operator-profile", () -> Navigator.goTo(Route.PROFILE)));
    }

    /** Fait défiler la page affichée (0 = haut, 1 = bas). */
    private void scrollPage(double v) {
        javafx.scene.control.ScrollPane sp = (javafx.scene.control.ScrollPane) scene.getRoot().lookup(".scroll-pane");
        sp.layout();
        sp.setVvalue(v);
    }


    /** Clique le premier bouton visible portant ce texte. */
    private void click(String text) {
        scene.getRoot().lookupAll(".button").stream()
                .filter(n -> n instanceof javafx.scene.control.ButtonBase b && text.equals(b.getText()))
                .map(n -> (javafx.scene.control.ButtonBase) n)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Bouton introuvable : " + text))
                .fire();
    }

    /** Ouvre la demande dont la ligne contient ce titre. */
    private void openRequest(String title) {
        scene.getRoot().lookupAll(".request-row").stream()
                .filter(row -> row.lookupAll(".label").stream()
                        .anyMatch(l -> l instanceof javafx.scene.control.Label lb && title.equals(lb.getText())))
                .findFirst()
                .orElseThrow()
                .getOnMouseClicked().handle(null);
    }

    private static void login(String email) {
        Navigator.showMain(Services.auth().login(email, MockStore.DEMO_PASSWORD));
    }

    public void start() {
        try {
            Files.createDirectories(outputDir);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        next();
    }

    private void next() {
        if (index >= steps.size()) {
            System.out.println("Captures enregistrées dans " + outputDir.toAbsolutePath());
            Platform.runLater(Platform::exit);
            return;
        }
        Step step = steps.get(index++);
        try {
            step.action().run();
        } catch (RuntimeException e) {
            System.err.println("Étape « " + step.name() + " » en échec :");
            e.printStackTrace();
        }
        PauseTransition wait = new PauseTransition(Duration.millis(700));
        wait.setOnFinished(e -> {
            save(step.name());
            next();
        });
        wait.play();
    }

    private void save(String name) {
        if (System.getenv("FIXI_SVG") != null) {
            // Copie vectorielle éditable (import Figma) de l'écran, juste avant la capture PNG.
            try {
                Files.writeString(outputDir.resolve(name + ".svg"), SvgExporter.export(scene));
            } catch (IOException | RuntimeException e) {
                System.err.println("Export SVG impossible : " + name + " — " + e);
            }
        }
        WritableImage image = scene.snapshot(null);
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        try {
            ImageIO.write(out, "png", outputDir.resolve(name + ".png").toFile());
        } catch (IOException e) {
            System.err.println("Capture impossible : " + name + " — " + e.getMessage());
        }
    }
}
