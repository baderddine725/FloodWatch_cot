/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : BulletinManager.java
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
import tn.supcom.cot.api.controllers.repositories.BulletinRepository;
import tn.supcom.cot.api.controllers.repositories.StationRepository;
import tn.supcom.cot.api.dto.Requests;
import tn.supcom.cot.api.entities.Bulletin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Cycle de vie des bulletins : le serveur prépare un brouillon, une personne le corrige puis le publie.
 * Rien n'est publié automatiquement.
 */
@ApplicationScoped
@Transactional
public class BulletinManager {
    /** Le front-office n'affiche que le dernier ; quelques précédents suffisent au public. */
    private static final int PUBLIC_LIMIT = 20;
    private static final int STAFF_LIMIT = 200;

    private final BulletinRepository bulletins;
    private final StationRepository stations;

    /** Requis par CDI (proxy). */
    protected BulletinManager() {
        this(null, null);
    }

    @Inject
    public BulletinManager(BulletinRepository bulletins, StationRepository stations) {
        this.bulletins = bulletins;
        this.stations = stations;
    }

    /** Bulletins publiés (public). */
    public List<Bulletin> published() {
        return bulletins.findPublished(PUBLIC_LIMIT);
    }

    /** Tous les bulletins, brouillons compris (personnel). */
    public List<Bulletin> all() {
        return bulletins.findLatest(STAFF_LIMIT);
    }

    /** Prépare un brouillon d'après l'état actuel des stations. */
    public Bulletin prepare(String author) {
        var texts = BulletinWriter.draft(stations.listOrdered());
        return bulletins.persist(new Bulletin(texts.fr(), texts.ar(), author, Instant.now()));
    }

    /** Corrige un brouillon. */
    public Bulletin edit(UUID id, Requests.BulletinTexts texts) {
        if (texts == null || (texts.textFr() == null && texts.textAr() == null)) {
            throw new IllegalArgumentException("textFr or textAr is required");
        }
        var b = bulletins.lock(id);
        b.edit(texts.textFr(), texts.textAr());
        return b;
    }

    /** Publie un brouillon relu. */
    public Bulletin publish(UUID id, String by) {
        var b = bulletins.lock(id);
        b.publish(by, Instant.now());
        return b;
    }
}
