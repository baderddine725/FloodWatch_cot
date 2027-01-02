/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : CitizenPreferences.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.entities;

import jakarta.persistence.*;
import tn.supcom.cot.core.entities.UUIDPKEntity;
import tn.supcom.cot.iam.entities.Identity;

import java.util.List;

/**
 * Préférences d'un compte (stations favorites, rayon d'alerte), retrouvées sur tous ses appareils.
 * <p>Une seule ligne par compte, effacée par la base avec le compte. La position du citoyen n'est pas
 * enregistrée ici : elle reste sur son appareil.</p>
 */
@Entity
@Table(name = "citizen_preferences")
public class CitizenPreferences extends UUIDPKEntity {
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "identity_id", nullable = false, unique = true, updatable = false,
            foreignKey = @ForeignKey(name = "fk_citizen_preferences_identity", foreignKeyDefinition =
                    "foreign key (identity_id) references identities (id) on delete cascade"))
    private Identity identity;
    /** Codes de stations séparés par des espaces (un code n'en contient jamais, voir StationManager). */
    @Column(nullable = false, columnDefinition = "text")
    private String favorites = "";
    @Column(name = "radius_km", nullable = false)
    private double radiusKm;

    /** Requis par JPA. */
    protected CitizenPreferences() {
    }

    public CitizenPreferences(Identity identity) {
        this.identity = identity;
    }

    public Identity getIdentity() { return identity; }
    public List<String> getFavorites() { return favorites.isEmpty() ? List.of() : List.of(favorites.split(" ")); }
    public void setFavorites(List<String> codes) { this.favorites = String.join(" ", codes); }
    public double getRadiusKm() { return radiusKm; }
    public void setRadiusKm(double radiusKm) { this.radiusKm = radiusKm; }
}
