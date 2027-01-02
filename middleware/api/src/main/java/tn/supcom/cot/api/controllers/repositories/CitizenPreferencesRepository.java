/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : CitizenPreferencesRepository.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.repositories;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import tn.supcom.cot.api.entities.CitizenPreferences;
import tn.supcom.cot.core.controllers.repositories.AbstractRepository;
import tn.supcom.cot.iam.entities.Identity;

import java.util.Optional;
import java.util.UUID;

/** Accès aux préférences des comptes. */
@ApplicationScoped
public class CitizenPreferencesRepository extends AbstractRepository<CitizenPreferences, UUID> {
    @PersistenceContext(unitName = "floodwatch")
    private EntityManager em;

    public CitizenPreferencesRepository() {
        super(CitizenPreferences.class);
    }

    @Override
    protected EntityManager em() {
        return em;
    }

    /** Préférences du compte, s'il en a déjà enregistré. */
    public Optional<CitizenPreferences> findByAccount(UUID account) {
        return first(em.createQuery("select p from CitizenPreferences p where p.identity.id = :account", CitizenPreferences.class)
                .setParameter("account", account));
    }

    /**
     * Lit le compte et le verrouille jusqu'à la fin de la transaction : deux appareils qui enregistrent en même
     * temps passent l'un après l'autre, sans créer deux lignes pour le même compte.
     */
    public Optional<Identity> lockAccount(UUID account) {
        return Optional.ofNullable(em.find(Identity.class, account, LockModeType.PESSIMISTIC_WRITE));
    }
}
