package ma.fixi.view.operator;

import java.time.LocalDate;
import ma.fixi.model.ClientType;
import ma.fixi.model.RequestStatus;
import ma.fixi.model.Urgency;

/**
 * Une demande de service vue par le portail opérateur (une ligne d'analyse).
 *
 * <p>Interface seule : ces lignes sont produites par {@link OpsDataset} côté écran.
 * Quand un service d'analyse existera, il renverra la même forme de données.</p>
 *
 * @param amount             montant du devis accepté en MAD (0 si aucun devis n'a été accepté)
 * @param quotes             nombre de devis reçus
 * @param firstResponseHours délai entre la demande et le premier devis, en heures (-1 si aucun devis)
 * @param rating             note laissée par le client, de 1 à 5 (0 si pas encore évaluée)
 */
public record OpsRecord(
        String reference,
        LocalDate createdAt,
        String city,
        String trade,
        RequestStatus status,
        Urgency urgency,
        ClientType clientType,
        double amount,
        int quotes,
        double firstResponseHours,
        int rating,
        String artisan,
        boolean artisanVerified,
        String client) {

    /** Au moins un devis a été envoyé. */
    public boolean hasQuote() {
        return quotes > 0;
    }

    /** Un devis a été accepté : la demande compte dans le volume d'affaires. */
    public boolean isWon() {
        return amount > 0;
    }

    /** Travaux terminés et validés par le client. */
    public boolean isFinished() {
        return status.isFinished();
    }

    public boolean isRated() {
        return rating > 0;
    }

    public boolean isDisputed() {
        return status == RequestStatus.DISPUTED;
    }
}
