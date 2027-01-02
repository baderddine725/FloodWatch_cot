/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : ExplanationDto.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.dto;

import tn.supcom.cot.api.controllers.assistant.SituationFacts;

import java.time.Instant;

/**
 * Explication de la situation d'une station.
 *
 * @param source {@code llm} (rédigée par l'IA, puis contrôlée) ou {@code fallback} (phrases fixes)
 * @param facts  valeurs utilisées, affichées pour que l'opérateur puisse vérifier
 */
public record ExplanationDto(String text, String source, SituationFacts facts, Instant generatedAt) {
}
