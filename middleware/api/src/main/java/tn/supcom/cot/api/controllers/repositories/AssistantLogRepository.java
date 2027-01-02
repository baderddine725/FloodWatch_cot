/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : AssistantLogRepository.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.repositories;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import tn.supcom.cot.api.entities.AssistantLog;
import tn.supcom.cot.core.controllers.repositories.AbstractRepository;

import java.util.UUID;

/** Accès aux traces de l'assistant. */
@ApplicationScoped
public class AssistantLogRepository extends AbstractRepository<AssistantLog, UUID> {
    @PersistenceContext(unitName = "floodwatch")
    private EntityManager em;

    public AssistantLogRepository() {
        super(AssistantLog.class);
    }

    @Override
    protected EntityManager em() {
        return em;
    }

    /** Enregistre dans sa propre transaction : aucune n'est ouverte pendant l'appel à l'IA. */
    @Override
    @Transactional
    public AssistantLog persist(AssistantLog log) {
        return super.persist(log);
    }
}
