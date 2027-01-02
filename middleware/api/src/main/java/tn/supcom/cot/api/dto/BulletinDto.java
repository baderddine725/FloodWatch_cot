/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : BulletinDto.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.dto;

import tn.supcom.cot.api.entities.Bulletin;

import java.time.Instant;
import java.util.UUID;

/** Bulletin exposé par l'API. Les champs {@code null} sont absents du JSON. */
public record BulletinDto(UUID id, String textFr, String textAr, String status, String author, Instant createdAt,
                          Instant publishedAt, String publishedBy) {
    /** Vue du personnel : tout le bulletin. */
    public static BulletinDto of(Bulletin b) {
        return new BulletinDto(b.getId(), b.getTextFr(), b.getTextAr(), b.getStatus().name(), b.getAuthor(),
                b.getCreatedAt(), b.getPublishedAt(), b.getPublishedBy());
    }

    /** Vue publique : sans les noms de compte du personnel. */
    public static BulletinDto publicOf(Bulletin b) {
        return new BulletinDto(b.getId(), b.getTextFr(), b.getTextAr(), b.getStatus().name(), null, null,
                b.getPublishedAt(), null);
    }
}
