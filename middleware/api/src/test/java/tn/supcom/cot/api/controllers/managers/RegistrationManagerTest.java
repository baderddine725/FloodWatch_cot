/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end (tests)
 *  Fichier   : RegistrationManagerTest.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.managers;

import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tn.supcom.cot.api.controllers.repositories.IdentityRepository;
import tn.supcom.cot.api.dto.Requests;
import tn.supcom.cot.api.dto.UserDto;
import tn.supcom.cot.iam.entities.Identity;
import tn.supcom.cot.iam.security.PasswordHasher;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Inscription d'un citoyen : rôle imposé, contrôles, doublons, limite par adresse IP. */
class RegistrationManagerTest {
    /** Dépôt en mémoire : mêmes règles de comparaison que les requêtes JPQL. */
    private static final class MemoryRepository extends IdentityRepository {
        private final List<Identity> saved = new ArrayList<>();
        private PersistenceException failure;

        @Override
        public boolean usernameTaken(String username) {
            return saved.stream().anyMatch(i -> i.getUsername().equalsIgnoreCase(username));
        }

        @Override
        public boolean emailTaken(String email) {
            return saved.stream().anyMatch(i -> email.equalsIgnoreCase(i.getEmail()));
        }

        @Override
        public void insert(Identity identity) {
            if (failure != null) throw failure;
            saved.add(identity);
        }
    }

    private static final String IP = "41.226.0.1";
    private final MemoryRepository repository = new MemoryRepository();
    private final RegistrationManager manager = manager(5);

    private RegistrationManager manager(int maxPerHour) {
        return new RegistrationManager(repository, new RateLimiter(maxPerHour, Duration.ofHours(1), Clock.systemUTC()));
    }

    private static Requests.Register request(String username, String email) {
        return new Requests.Register("Sami Ben Ali", username, email, "motdepasse");
    }

    private void assertRefused(int status, String message, Requests.Register req) {
        var e = assertThrows(RegistrationManager.Refused.class, () -> manager.register(req, IP));
        assertEquals(status, e.status());
        assertEquals(message, e.getMessage());
    }

    @Test
    void createsAnEnabledCitizenWithAHashedPassword() {
        var i = manager.register(new Requests.Register("  Sami Ben Ali ", " sami.ariana ", " Sami@Exemple.TN ", "motdepasse"), IP);
        assertEquals(List.of(i), repository.saved);
        assertEquals(1L, i.getRoles(), "roles = 1 : CITIZEN seul");
        assertTrue(i.isEnabled());
        assertEquals("Sami Ben Ali", i.getFullName());
        assertEquals("sami.ariana", i.getUsername());
        assertEquals("sami@exemple.tn", i.getEmail());
        assertNotEquals("motdepasse", i.getPassword());
        assertTrue(PasswordHasher.verify("motdepasse", i.getPassword()));
        assertNull(i.getLastLoginAt(), "s'inscrire n'est pas se connecter");
        var dto = UserDto.of(i);
        assertEquals(List.of("CITIZEN"), dto.roles());
        assertEquals("sami@exemple.tn", dto.email());
    }

    @Test
    void requestHasNoRoleField() {
        var fields = Arrays.stream(Requests.Register.class.getRecordComponents()).map(c -> c.getName()).toList();
        assertEquals(List.of("fullName", "username", "email", "password"), fields);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "NULL, sami, sami@exemple.tn, motdepasse, fullName",
            "'   ', sami, sami@exemple.tn, motdepasse, fullName",
            "Sami, NULL, sami@exemple.tn, motdepasse, username",
            "Sami, ab, sami@exemple.tn, motdepasse, username",
            "Sami, sami ben, sami@exemple.tn, motdepasse, username",
            "Sami, <b>sami</b>, sami@exemple.tn, motdepasse, username",
            "Sami, sami, NULL, motdepasse, email",
            "Sami, sami, sami.exemple.tn, motdepasse, email",
            "Sami, sami, sami@exemple, motdepasse, email",
            "Sami, sami, sami@exemple.tn, NULL, password",
            "Sami, sami, sami@exemple.tn, 1234567, password"})
    void invalidInputNamesTheField(String fullName, String username, String email, String password, String field) {
        var e = assertThrows(IllegalArgumentException.class,
                () -> manager.register(new Requests.Register(fullName, username, email, password), IP));
        assertTrue(e.getMessage().contains(field), e.getMessage());
        assertTrue(repository.saved.isEmpty());
    }

    @Test
    void missingBodyAndOversizedPasswordAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> manager.register(null, IP));
        assertThrows(IllegalArgumentException.class, () -> manager.register(
                new Requests.Register("Sami", "sami", "sami@exemple.tn", "x".repeat(RegistrationManager.PASSWORD_MAX + 1)), IP));
    }

    @Test
    void duplicatesAreRefusedWhateverTheCase() {
        manager.register(request("sami", "sami@exemple.tn"), IP);
        assertRefused(409, "username already exists", request("SAMI", "autre@exemple.tn"));
        assertRefused(409, "email already exists", request("autre", "Sami@Exemple.tn"));
        assertEquals(1, repository.saved.size());
    }

    @Test
    void onlyAcceptedRequestsCountTowardsTheLimit() {
        var two = manager(2);
        two.register(request("user1", "u1@exemple.tn"), IP);
        assertThrows(RegistrationManager.Refused.class, () -> two.register(request("user1", "u2@exemple.tn"), IP));
        assertThrows(IllegalArgumentException.class, () -> two.register(request("x", "u2@exemple.tn"), IP));
        two.register(request("user2", "u2@exemple.tn"), IP);
        var e = assertThrows(RegistrationManager.Refused.class, () -> two.register(request("user3", "u3@exemple.tn"), IP));
        assertEquals(429, e.status());
        assertEquals(2, repository.saved.size());
        two.register(request("user3", "u3@exemple.tn"), "41.226.0.2");
        assertEquals(3, repository.saved.size(), "une autre adresse peut s'inscrire");
    }

    @Test
    void simultaneousDuplicateDetectedByTheDatabaseIsAConflict() {
        repository.failure = new PersistenceException(new SQLException(
                "duplicate key value violates unique constraint\n  Detail: Key (email)=(sami@exemple.tn) already exists.", "23505"));
        assertRefused(409, "email already exists", request("sami", "sami@exemple.tn"));
        repository.failure = new PersistenceException(new SQLException(
                "duplicate key value violates unique constraint\n  Detail: Key (username)=(sami) already exists.", "23505"));
        assertRefused(409, "username already exists", request("sami", "sami@exemple.tn"));
        repository.failure = new PersistenceException(new SQLException("connection lost", "08006"));
        var e = assertThrows(PersistenceException.class, () -> manager.register(request("sami", "sami@exemple.tn"), IP));
        assertSame(repository.failure, e, "une panne n'est pas présentée comme un doublon");
    }
}
