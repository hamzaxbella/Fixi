package ma.fixi.config;

import ma.fixi.service.Services;
import ma.fixi.service.jdbc.JdbcArtisanService;
import ma.fixi.service.jdbc.JdbcAuthService;
import ma.fixi.service.jdbc.JdbcCityService;
import ma.fixi.service.jdbc.JdbcMessageService;
import ma.fixi.service.jdbc.JdbcRequestService;
import ma.fixi.service.jdbc.JdbcTradeService;
import ma.fixi.service.mock.MockArtisanService;
import ma.fixi.service.mock.MockAuthService;
import ma.fixi.service.mock.MockCityService;
import ma.fixi.service.mock.MockMessageService;
import ma.fixi.service.mock.MockRequestService;
import ma.fixi.service.mock.MockStore;
import ma.fixi.service.mock.MockTradeService;

/**
 * Configuration des services de l'application Fixi.
 * Toutes les interfaces sont branchées sur les implémentations JDBC connectées à MySQL.
 *
 * <p>Mode démonstration (développement de l'interface, captures d'écran) : lancer avec
 * {@code FIXI_MODE=demo}, ou avec {@code FIXI_SCREENSHOTS}. Les services fictifs en mémoire sont alors
 * utilisés et l'écran de connexion propose les comptes de démonstration. Sans cette variable, rien ne change.</p>
 */
public final class ServiceConfig {

    private ServiceConfig() {
    }

    public static void install() {
        if (demoRequested()) {
            MockStore store = new MockStore();
            Services.register(
                    new MockAuthService(store),
                    new MockTradeService(store),
                    new MockCityService(store),
                    new MockArtisanService(store),
                    new MockRequestService(store),
                    new MockMessageService(store));
            return;
        }
        Services.register(
                new JdbcAuthService(),
                new JdbcTradeService(),
                new JdbcCityService(),
                new JdbcArtisanService(),
                new JdbcRequestService(),
                new JdbcMessageService());
    }

    private static boolean demoRequested() {
        String screenshots = System.getenv("FIXI_SCREENSHOTS");
        return "demo".equalsIgnoreCase(System.getenv("FIXI_MODE"))
                || (screenshots != null && !screenshots.isBlank());
    }

    /**
     * Vrai si l'authentification est en mode démonstration fictif.
     */
    public static boolean isDemoMode() {
        return Services.auth() instanceof MockAuthService;
    }
}
