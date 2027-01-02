/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : Bulletin.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.entities;

import jakarta.persistence.*;
import tn.supcom.cot.core.entities.UUIDPKEntity;

import java.time.Instant;

/**
 * Bulletin destiné aux citoyens, en français et en arabe. Il naît brouillon et ne devient public que par
 * {@link #publish}, appelée à la demande d'un opérateur ; il ne change plus ensuite.
 */
@Entity
@Table(name = "bulletins", indexes = @Index(name = "ix_bulletins_published", columnList = "published_at"))
public class Bulletin extends UUIDPKEntity {
    /** Longueur maximale d'un texte, identique à celle de la page Bulletins. */
    public static final int MAX_LENGTH = 2000;

    /** Le bulletin est déjà public : il ne peut plus être modifié ni publié (409). */
    public static class AlreadyPublishedException extends RuntimeException {
        public AlreadyPublishedException() {
            super("bulletin already published");
        }
    }

    @Column(name = "text_fr", nullable = false, length = MAX_LENGTH)
    private String textFr;
    @Column(name = "text_ar", nullable = false, length = MAX_LENGTH)
    private String textAr;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BulletinStatus status = BulletinStatus.DRAFT;
    @Column(nullable = false, length = 191, updatable = false)
    private String author;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "published_at")
    private Instant publishedAt;
    @Column(name = "published_by", length = 191)
    private String publishedBy;

    /** Requis par JPA. */
    protected Bulletin() {
    }

    public Bulletin(String textFr, String textAr, String author, Instant createdAt) {
        this.textFr = checked(textFr);
        this.textAr = checked(textAr);
        this.author = author;
        this.createdAt = createdAt;
    }

    /** Corrige le brouillon ; un texte {@code null} reste inchangé, un texte vide est accepté jusqu'à la publication. */
    public void edit(String fr, String ar) {
        requireDraft();
        if (fr != null) textFr = checked(fr);
        if (ar != null) textAr = checked(ar);
    }

    /** Rend le bulletin public. Les deux langues sont obligatoires. */
    public void publish(String by, Instant at) {
        requireDraft();
        if (textFr.isEmpty() || textAr.isEmpty()) throw new IllegalArgumentException("both texts are required");
        status = BulletinStatus.PUBLISHED;
        publishedBy = by;
        publishedAt = at;
    }

    private void requireDraft() {
        if (status != BulletinStatus.DRAFT) throw new AlreadyPublishedException();
    }

    private static String checked(String text) {
        String t = text.strip();
        if (t.length() > MAX_LENGTH) throw new IllegalArgumentException("text must have at most " + MAX_LENGTH + " characters");
        if (t.indexOf('\0') >= 0) throw new IllegalArgumentException("invalid character in text"); // refusé par PostgreSQL
        return t;
    }

    public String getTextFr() { return textFr; }
    public String getTextAr() { return textAr; }
    public BulletinStatus getStatus() { return status; }
    public String getAuthor() { return author; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPublishedAt() { return publishedAt; }
    public String getPublishedBy() { return publishedBy; }
}
