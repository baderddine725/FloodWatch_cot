/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : AssistantLog.java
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
 * Trace d'une explication demandée : qui, quelle station, quelles valeurs, quel texte, et pourquoi l'IA n'a pas été
 * utilisée le cas échéant. Sert à évaluer l'assistant ; aucune décision n'en dépend.
 */
@Entity
@Table(name = "assistant_logs", indexes = @Index(name = "ix_assistant_logs_created", columnList = "created_at"))
public class AssistantLog extends UUIDPKEntity {
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    /** Code et non clé étrangère : la trace survit à la suppression de la station. */
    @Column(name = "station_code", nullable = false, length = 64)
    private String stationCode;
    @Column(name = "requested_by", nullable = false, length = 191)
    private String requestedBy;
    /** « llm » ou « fallback ». */
    @Column(nullable = false, length = 8)
    private String source;
    /** Modèle appelé ; {@code null} si aucun appel n'a été fait. */
    @Column(length = 64)
    private String model;
    /** Raison du texte automatique ; {@code null} si le texte vient de l'IA. */
    @Column(length = 120)
    private String reason;
    @Column(nullable = false, columnDefinition = "text")
    private String facts;
    @Column(nullable = false, columnDefinition = "text")
    private String answer;
    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    /** Requis par JPA. */
    protected AssistantLog() {
    }

    public AssistantLog(Instant createdAt, String stationCode, String requestedBy, String source, String model, String reason,
                        String facts, String answer, long durationMs) {
        this.createdAt = createdAt;
        this.stationCode = stationCode;
        this.requestedBy = requestedBy;
        this.source = source;
        this.model = model == null || model.length() <= 64 ? model : model.substring(0, 64);
        this.reason = reason == null || reason.length() <= 120 ? reason : reason.substring(0, 120);
        this.facts = facts;
        this.answer = answer;
        this.durationMs = durationMs;
    }

    public String getStationCode() { return stationCode; }
    public String getRequestedBy() { return requestedBy; }
    public String getSource() { return source; }
    public String getModel() { return model; }
    public String getReason() { return reason; }
    public String getFacts() { return facts; }
    public String getAnswer() { return answer; }
}
