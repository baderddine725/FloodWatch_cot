/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : PreferencesManager.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.managers;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import tn.supcom.cot.api.controllers.repositories.CitizenPreferencesRepository;
import tn.supcom.cot.api.controllers.repositories.IdentityRepository;
import tn.supcom.cot.api.controllers.repositories.StationRepository;
import tn.supcom.cot.api.dto.PreferencesDto;
import tn.supcom.cot.api.entities.CitizenPreferences;
import tn.supcom.cot.api.entities.Station;
import tn.supcom.cot.iam.entities.Identity;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Préférences d'un compte. Chaque méthode reçoit l'identifiant du compte connecté (sujet du jeton) :
 * rien dans la requête ne permet d'en désigner un autre.
 */
@ApplicationScoped
@Transactional
public class PreferencesManager {
    /** Rayon d'alerte accepté (km), identique à {@code RADIUS} dans frontoffice/js/preferences.js. */
    static final double MIN_RADIUS_KM = 1;
    static final double MAX_RADIUS_KM = 10;

    private final CitizenPreferencesRepository preferences;
    private final IdentityRepository identities;
    private final StationRepository stations;

    /** Requis par CDI (proxy). */
    protected PreferencesManager() {
        this(null, null, null);
    }

    @Inject
    public PreferencesManager(CitizenPreferencesRepository preferences, IdentityRepository identities,
                              StationRepository stations) {
        this.preferences = preferences;
        this.identities = identities;
        this.stations = stations;
    }

    /** @return les préférences du compte, ou vide si le compte n'existe plus ou est désactivé */
    public Optional<PreferencesDto> read(UUID account) {
        return identities.findById(account).filter(Identity::isEnabled).map(i -> preferences.findByAccount(account)
                .map(p -> new PreferencesDto(existing(p.getFavorites()), p.getRadiusKm()))
                .orElseGet(() -> new PreferencesDto(List.of(), null)));
    }

    /**
     * Remplace les préférences du compte. Les codes de stations inconnus sont ignorés : une station supprimée
     * ne doit pas empêcher un appareil d'enregistrer le reste.
     *
     * @return les préférences enregistrées, ou vide si le compte n'existe plus ou est désactivé
     * @throws IllegalArgumentException si un champ manque ou si le rayon est hors limites
     */
    public Optional<PreferencesDto> save(UUID account, PreferencesDto wanted) {
        if (wanted == null || wanted.favorites() == null || wanted.radiusKm() == null) {
            throw new IllegalArgumentException("favorites and radiusKm are required");
        }
        double radius = wanted.radiusKm();
        if (!(radius >= MIN_RADIUS_KM && radius <= MAX_RADIUS_KM)) {
            throw new IllegalArgumentException("radiusKm must be between 1 and 10");
        }
        return preferences.lockAccount(account).filter(Identity::isEnabled).map(identity -> {
            var p = preferences.findByAccount(account)
                    .orElseGet(() -> preferences.persist(new CitizenPreferences(identity)));
            p.setFavorites(existing(wanted.favorites()));
            p.setRadiusKm(radius);
            return new PreferencesDto(p.getFavorites(), p.getRadiusKm());
        });
    }

    /** Garde les codes de stations existantes, sans doublon et dans l'ordre reçu. */
    private List<String> existing(Collection<String> codes) {
        var known = stations.listOrdered().stream().map(Station::getCode).collect(Collectors.toSet());
        return codes.stream().filter(c -> c != null && known.contains(c)).distinct().toList();
    }
}
