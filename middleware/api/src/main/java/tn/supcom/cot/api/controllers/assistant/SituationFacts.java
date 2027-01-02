/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : SituationFacts.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.assistant;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import tn.supcom.cot.api.controllers.alerting.AlertLevel;
import tn.supcom.cot.api.entities.BarrierState;
import tn.supcom.cot.api.entities.Station;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/**
 * Valeurs d'une station utilisées pour expliquer sa situation, et seules données envoyées à l'IA :
 * ni nom, ni compte, ni position. Un champ {@code null} (donnée inconnue) est absent du JSON.
 * <p>Station muette ou capteur défaillant : tendance, pluie et prévision ne sont plus à jour, elles sont retirées ;
 * {@code minutesSinceMeasurement} donne l'âge de la dernière mesure.</p>
 */
public record SituationFacts(AlertLevel alertLevel, Double levelCm, Double levelPct, Double slopeCmPerMin, Double rain,
                             Double minutesToOverflow, BarrierState barrier, String alertReasons,
                             Boolean offline, Boolean sensorFault, Long minutesSinceMeasurement) {
    /** En dessous (cm/min), le niveau est dit stable. */
    static final double STABLE = 0.05;

    public static SituationFacts of(Station s, Instant now) {
        boolean current = s.isOnline() && !s.isSensorFault();
        var measured = s.getLastMeasurementAt();
        return new SituationFacts(s.getAlertLevel(), s.getLevelCm(), s.getLevelPct(),
                current ? s.getSlopeCmPerMin() : null, s.isOnline() ? s.getRain() : null,
                current ? s.getMinutesToOverflow() : null, s.getBarrier(),
                current && s.getAlertReasons() != null && !s.getAlertReasons().isBlank() ? s.getAlertReasons() : null,
                s.isOnline() ? null : true, s.isSensorFault() ? true : null,
                current || measured == null ? null : Math.max(0, Duration.between(measured, now).toMinutes()));
    }

    /** @return vrai si les mesures décrivent la situation actuelle */
    boolean current() {
        return offline == null && sensorFault == null && levelCm != null && levelPct != null;
    }

    /** Sens de variation du niveau : 1 (monte), -1 (baisse), 0 (stable ou inconnu). */
    int trend() {
        if (slopeCmPerMin == null || Math.abs(slopeCmPerMin) < STABLE) return 0;
        return slopeCmPerMin > 0 ? 1 : -1;
    }

    static String color(AlertLevel level) {
        return level.label().toLowerCase(java.util.Locale.ROOT);
    }

    static BigDecimal round(double v, int digits) {
        return BigDecimal.valueOf(v).setScale(digits, RoundingMode.HALF_UP);
    }

    /** Données envoyées à l'IA : noms en français, unités explicites, valeurs déjà arrondies. */
    JsonObject forModel() {
        var b = Json.createObjectBuilder().add("niveau_alerte", color(alertLevel));
        if (levelCm != null) b.add("niveau_eau_cm", round(levelCm, 1));
        if (levelPct != null) b.add("part_du_niveau_critique_pourcent", round(levelPct, 0));
        if (slopeCmPerMin != null) {
            b.add("tendance", trend() > 0 ? "monte" : trend() < 0 ? "baisse" : "stable");
            if (trend() != 0) b.add("vitesse_cm_par_min", round(Math.abs(slopeCmPerMin), 1));
        }
        if (rain != null) b.add("pluie_pourcent", round(rain * 100, 0));
        if (minutesToOverflow != null) {
            if (minutesToOverflow < 1) b.add("debordement", "imminent");
            else b.add("debordement_estime_dans_min", round(minutesToOverflow, 0));
        }
        b.add("barriere", switch (barrier) {
            case OPEN -> "ouverte";
            case CLOSED -> "fermée";
            case UNKNOWN -> "état inconnu";
        });
        if (alertReasons != null) b.add("raisons_de_l_alerte", alertReasons);
        if (offline != null) b.add("station", "ne répond plus");
        if (sensorFault != null) b.add("capteur_de_niveau", "défaillant");
        if (minutesSinceMeasurement != null) b.add("derniere_mesure_il_y_a_min", minutesSinceMeasurement);
        return b.build();
    }
}
