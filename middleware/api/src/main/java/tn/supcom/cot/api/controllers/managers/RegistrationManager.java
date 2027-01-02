/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : RegistrationManager.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.managers;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.PersistenceException;
import tn.supcom.cot.api.controllers.repositories.IdentityRepository;
import tn.supcom.cot.api.dto.Requests;
import tn.supcom.cot.iam.entities.Identity;
import tn.supcom.cot.iam.security.PasswordHasher;
import tn.supcom.cot.iam.security.Role;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Inscription des citoyens : contrôle de la saisie, unicité, limite par adresse IP, création du compte.
 * <p>Le rôle est imposé ici ({@link Role#CITIZEN}) : la requête n'a pas de champ « rôle », et un champ
 * ajouté par le client est ignoré. Les comptes opérateur et administrateur ne se créent que par
 * {@code UserResource}, réservé aux administrateurs.</p>
 * <p>Chaque message d'erreur nomme le champ en cause (username, email, password) : le front-end s'en
 * sert pour afficher l'erreur sous ce champ.</p>
 */
@ApplicationScoped
public class RegistrationManager {
    static final int PASSWORD_MIN = 8;
    /** Évite de hacher un texte démesuré envoyé par un client anonyme. */
    static final int PASSWORD_MAX = 128;
    private static final int FULL_NAME_MAX = 100;
    private static final int EMAIL_MAX = 150;
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9._-]{3,50}");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}");
    /** Code SQL standard d'une violation de contrainte d'unicité. */
    private static final String UNIQUE_VIOLATION = "23505";

    /** Inscription refusée, avec le statut HTTP à renvoyer (409 ou 429). */
    public static class Refused extends RuntimeException {
        private final int status;

        Refused(int status, String message) {
            super(message);
            this.status = status;
        }

        public int status() {
            return status;
        }
    }

    private final IdentityRepository identities;
    private final RateLimiter limiter;

    /** Requis par CDI (proxy). */
    protected RegistrationManager() {
        this(null, null);
    }

    @Inject
    public RegistrationManager(IdentityRepository identities) {
        this(identities, new RateLimiter(AppConfig.getInt("registration.max.per.hour", 5), Duration.ofHours(1), Clock.systemUTC()));
    }

    RegistrationManager(IdentityRepository identities, RateLimiter limiter) {
        this.identities = identities;
        this.limiter = limiter;
    }

    /**
     * Crée un compte citoyen. À appeler dans une transaction.
     *
     * @param req saisie du visiteur
     * @param ip  adresse du client, pour la limite d'inscriptions
     * @return le compte créé
     * @throws IllegalArgumentException saisie invalide (400)
     * @throws Refused                  identifiant ou e-mail déjà pris (409), trop d'inscriptions (429)
     */
    public Identity register(Requests.Register req, String ip) {
        if (req == null) throw new IllegalArgumentException("body required");
        String fullName = text(req.fullName());
        String username = text(req.username());
        String email = text(req.email()).toLowerCase(Locale.ROOT);
        String password = req.password() == null ? "" : req.password();
        if (fullName.isEmpty() || fullName.length() > FULL_NAME_MAX) {
            throw new IllegalArgumentException("fullName required (at most " + FULL_NAME_MAX + " characters)");
        }
        if (!USERNAME.matcher(username).matches()) {
            throw new IllegalArgumentException("username must have 3 to 50 characters (letters, digits, . _ -)");
        }
        if (email.length() > EMAIL_MAX || !EMAIL.matcher(email).matches()) throw new IllegalArgumentException("invalid email");
        if (password.length() < PASSWORD_MIN) {
            throw new IllegalArgumentException("password must have at least " + PASSWORD_MIN + " characters");
        }
        if (password.length() > PASSWORD_MAX) {
            throw new IllegalArgumentException("password must have at most " + PASSWORD_MAX + " characters");
        }
        if (identities.usernameTaken(username)) throw new Refused(409, "username already exists");
        if (identities.emailTaken(email)) throw new Refused(409, "email already exists");
        // Après les contrôles : une faute de frappe ne consomme pas d'essai. Avant le hachage, volontairement lent.
        if (!limiter.tryAcquire(ip)) throw new Refused(429, "too many registrations, retry later");

        var i = new Identity();
        i.setUsername(username);
        i.setFullName(fullName);
        i.setEmail(email);
        i.setPassword(PasswordHasher.hash(password));
        i.setRoles(Role.toMask(EnumSet.of(Role.CITIZEN)));
        try {
            identities.insert(i);
        } catch (PersistenceException e) {
            throw duplicate(e);
        }
        return i;
    }

    /** Deux inscriptions identiques au même instant : la contrainte d'unicité de la base tranche. */
    private static RuntimeException duplicate(PersistenceException e) {
        for (Throwable c = e; c != null; c = c.getCause()) {
            if (c instanceof SQLException sql && UNIQUE_VIOLATION.equals(sql.getSQLState())) {
                boolean onEmail = String.valueOf(sql.getMessage()).contains("(email)");
                return new Refused(409, (onEmail ? "email" : "username") + " already exists");
            }
        }
        return e;
    }

    private static String text(String s) {
        return s == null ? "" : s.strip();
    }
}
