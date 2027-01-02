/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end (tests)
 *  Fichier   : PreferencesManagerTest.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.managers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tn.supcom.cot.api.controllers.repositories.CitizenPreferencesRepository;
import tn.supcom.cot.api.controllers.repositories.IdentityRepository;
import tn.supcom.cot.api.controllers.repositories.StationRepository;
import tn.supcom.cot.api.dto.PreferencesDto;
import tn.supcom.cot.api.entities.CitizenPreferences;
import tn.supcom.cot.api.entities.Station;
import tn.supcom.cot.iam.entities.Identity;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Préférences : isolation entre les comptes, stations existantes, rayon de 1 à 10 km. */
class PreferencesManagerTest {
    private final Map<UUID, Identity> accounts = new HashMap<>();
    private final List<CitizenPreferences> rows = new ArrayList<>();
    private final List<Station> stations = new ArrayList<>();
    private UUID amal;
    private UUID sami;

    private final PreferencesManager manager = new PreferencesManager(new CitizenPreferencesRepository() {
        @Override
        public Optional<CitizenPreferences> findByAccount(UUID account) {
            return rows.stream().filter(p -> p.getIdentity().getId().equals(account)).findFirst();
        }

        @Override
        public Optional<Identity> lockAccount(UUID account) {
            return Optional.ofNullable(accounts.get(account));
        }

        @Override
        public CitizenPreferences persist(CitizenPreferences p) {
            rows.add(p);
            return p;
        }
    }, new IdentityRepository() {
        @Override
        public Optional<Identity> findById(UUID id) {
            return Optional.ofNullable(accounts.get(id));
        }
    }, new StationRepository() {
        @Override
        public List<Station> listOrdered() {
            return stations;
        }
    });

    @BeforeEach
    void twoAccountsAndTwoStations() {
        amal = account("amal");
        sami = account("sami");
        for (var code : List.of("upstream-01", "wadi-01")) {
            var s = new Station();
            s.setCode(code);
            stations.add(s);
        }
    }

    private UUID account(String username) {
        var i = new Identity();
        i.setUsername(username);
        accounts.put(i.getId(), i);
        return i.getId();
    }

    private static PreferencesDto prefs(double radius, String... favorites) {
        return new PreferencesDto(Arrays.asList(favorites), radius);
    }

    @Test
    void oneAccountNeverSeesNorChangesAnother() {
        manager.save(amal, prefs(3, "wadi-01"));
        assertEquals(new PreferencesDto(List.of(), null), manager.read(sami).orElseThrow(), "rien n'apparaît chez l'autre");
        manager.save(sami, prefs(8, "upstream-01"));
        assertEquals(prefs(3, "wadi-01"), manager.read(amal).orElseThrow(), "rien ne change chez le premier");
        assertEquals(prefs(8, "upstream-01"), manager.read(sami).orElseThrow());
    }

    @Test
    void savingAgainReplacesTheSameRow() {
        manager.save(amal, prefs(3, "wadi-01", "upstream-01"));
        assertEquals(prefs(4.5), manager.save(amal, prefs(4.5)).orElseThrow(), "favoris retirés");
        assertEquals(prefs(4.5), manager.read(amal).orElseThrow());
        assertEquals(1, rows.size());
    }

    @Test
    void unknownStationsAndDuplicatesAreIgnored() {
        assertEquals(prefs(5, "wadi-01", "upstream-01"),
                manager.save(amal, prefs(5, "wadi-01", "nulle-part", null, "upstream-01", "wadi-01", "")).orElseThrow());
        stations.removeIf(s -> s.getCode().equals("wadi-01"));
        assertEquals(prefs(5, "upstream-01"), manager.read(amal).orElseThrow(), "station supprimée depuis");
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, 0.99, 10.01, -3, Double.NaN, Double.POSITIVE_INFINITY})
    void radiusOutsideTheLimitsIsRejected(double radius) {
        assertThrows(IllegalArgumentException.class, () -> manager.save(amal, prefs(radius)));
        assertTrue(rows.isEmpty());
    }

    @Test
    void limitsAreAcceptedAndMissingFieldsRejected() {
        assertEquals(1, manager.save(amal, prefs(1)).orElseThrow().radiusKm());
        assertEquals(10, manager.save(amal, prefs(10)).orElseThrow().radiusKm());
        assertThrows(IllegalArgumentException.class, () -> manager.save(amal, null));
        assertThrows(IllegalArgumentException.class, () -> manager.save(amal, new PreferencesDto(null, 5.0)));
        assertThrows(IllegalArgumentException.class, () -> manager.save(amal, new PreferencesDto(List.of(), null)));
    }

    @Test
    void deletedOrDisabledAccountsHaveNoAccess() {
        accounts.get(sami).setEnabled(false);
        for (var id : List.of(sami, UUID.randomUUID())) {
            assertTrue(manager.read(id).isEmpty());
            assertTrue(manager.save(id, prefs(5)).isEmpty());
        }
        assertTrue(rows.isEmpty());
    }
}
