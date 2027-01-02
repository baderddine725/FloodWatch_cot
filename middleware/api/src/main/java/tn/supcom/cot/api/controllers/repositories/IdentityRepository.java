/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : IdentityRepository.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine
 *  Créé le   : 2026-11-02          Modifié le : 2027-01-02
 *  Version   : 1.1
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.repositories;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import tn.supcom.cot.core.controllers.repositories.AbstractRepository;
import tn.supcom.cot.iam.entities.Identity;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Accès aux identités (comptes utilisateurs). */
@ApplicationScoped
public class IdentityRepository extends AbstractRepository<Identity, UUID> {
    @PersistenceContext(unitName = "floodwatch")
    private EntityManager em;

    public IdentityRepository() {
        super(Identity.class);
    }

    @Override
    protected EntityManager em() {
        return em;
    }

    /** Recherche par nom d'utilisateur. */
    public Optional<Identity> findByUsername(String username) {
        return first(em.createQuery("select i from Identity i where i.username = :u", Identity.class)
                .setParameter("u", username));
    }

    /** Identifiant déjà pris, sans tenir compte de la casse (« Admin » ne peut pas imiter « admin »). */
    public boolean usernameTaken(String username) {
        return em.createQuery("select count(i) from Identity i where lower(i.username) = :u", Long.class)
                .setParameter("u", username.toLowerCase(Locale.ROOT)).getSingleResult() > 0;
    }

    /** Adresse e-mail déjà prise (adresses enregistrées en minuscules). */
    public boolean emailTaken(String email) {
        return em.createQuery("select count(i) from Identity i where i.email = :e", Long.class)
                .setParameter("e", email.toLowerCase(Locale.ROOT)).getSingleResult() > 0;
    }

    /** Insère tout de suite, pour qu'un doublon soit détecté ici et non à la fin de la transaction. */
    public void insert(Identity identity) {
        em.persist(identity);
        em.flush();
    }

    /**
     * Enregistre la date de connexion par une mise à jour directe : elle ne change pas la version de
     * l'entité, donc deux connexions simultanées au même compte ne provoquent pas de conflit (409).
     * L'objet déjà chargé garde la date de la connexion précédente.
     */
    public void recordLogin(UUID id, Instant at) {
        em.createQuery("update Identity i set i.lastLoginAt = :at where i.id = :id")
                .setParameter("at", at).setParameter("id", id).executeUpdate();
    }

    /** @return les identités triées par nom d'utilisateur */
    public List<Identity> listOrdered() {
        return em.createQuery("select i from Identity i order by i.username", Identity.class).getResultList();
    }
}
