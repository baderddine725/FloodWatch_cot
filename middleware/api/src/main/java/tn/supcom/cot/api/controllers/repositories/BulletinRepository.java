/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : BulletinRepository.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.repositories;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import tn.supcom.cot.api.entities.Bulletin;
import tn.supcom.cot.api.entities.BulletinStatus;
import tn.supcom.cot.core.controllers.repositories.AbstractRepository;

import java.util.List;
import java.util.UUID;

/** Accès aux bulletins. */
@ApplicationScoped
public class BulletinRepository extends AbstractRepository<Bulletin, UUID> {
    @PersistenceContext(unitName = "floodwatch")
    private EntityManager em;

    public BulletinRepository() {
        super(Bulletin.class);
    }

    @Override
    protected EntityManager em() {
        return em;
    }

    /** Bulletins publiés, du plus récent au plus ancien. */
    public List<Bulletin> findPublished(int limit) {
        return em.createQuery("select b from Bulletin b where b.status = :s order by b.publishedAt desc", Bulletin.class)
                .setParameter("s", BulletinStatus.PUBLISHED).setMaxResults(limit).getResultList();
    }

    /** Brouillons et bulletins publiés, du plus récent au plus ancien. */
    public List<Bulletin> findLatest(int limit) {
        return em.createQuery("select b from Bulletin b order by coalesce(b.publishedAt, b.createdAt) desc", Bulletin.class)
                .setMaxResults(limit).getResultList();
    }

    /**
     * Lit un bulletin et le verrouille jusqu'à la fin de la transaction : une correction et une publication
     * simultanées passent l'une après l'autre, donc rien ne change après la publication.
     *
     * @throws EntityNotFoundException si le bulletin n'existe pas
     */
    public Bulletin lock(UUID id) {
        var b = em.find(Bulletin.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (b == null) throw new EntityNotFoundException("bulletin not found");
        return b;
    }
}
