/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : PreferencesDto.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.dto;

import java.util.List;

/**
 * Préférences d'un compte, reçues et renvoyées par {@code /api/me/preferences}.
 *
 * @param favorites codes des stations favorites
 * @param radiusKm  rayon d'alerte (km) ; absent tant que rien n'a été enregistré
 */
public record PreferencesDto(List<String> favorites, Double radiusKm) {
}
