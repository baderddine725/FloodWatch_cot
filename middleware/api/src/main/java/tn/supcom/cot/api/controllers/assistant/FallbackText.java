/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : FallbackText.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.assistant;

import tn.supcom.cot.api.controllers.alerting.AlertLevel;

import java.util.ArrayList;
import java.util.Locale;

/** Explication rédigée avec des phrases fixes, sans IA : toujours disponible, et toujours exacte. */
final class FallbackText {
    private FallbackText() {
    }

    static String of(SituationFacts f) {
        var parts = new ArrayList<String>();
        if (f.current()) {
            parts.add("La station est au niveau " + level(f.alertLevel()) + ". L’eau atteint " + measure(f) + ".");
            if (f.slopeCmPerMin() != null) {
                String speed = number(Math.abs(f.slopeCmPerMin()), 1) + " cm par minute.";
                parts.add(f.trend() > 0 ? "Le niveau monte de " + speed
                        : f.trend() < 0 ? "Le niveau baisse de " + speed : "Le niveau est stable.");
            }
        } else {
            if (f.offline() != null) parts.add("La station ne répond plus : la situation actuelle n’est pas connue.");
            else if (f.sensorFault() != null) parts.add("Le capteur de niveau est défaillant : le niveau d’eau actuel n’est pas connu.");
            if (f.levelCm() == null || f.levelPct() == null) {
                parts.add("Aucune mesure n’est disponible.");
            } else {
                parts.add("Dernier niveau d’alerte connu : " + SituationFacts.color(f.alertLevel()) + ". Dernière mesure : " + measure(f)
                        + (f.minutesSinceMeasurement() == null ? "." : ", il y a " + f.minutesSinceMeasurement() + " min."));
            }
        }
        if (f.rain() != null && f.rain() > 0) parts.add("Il pleut (intensité " + number(f.rain() * 100, 0) + " %).");
        if (f.minutesToOverflow() != null) {
            parts.add(f.minutesToOverflow() < 1 ? "Le débordement est imminent."
                    : "À ce rythme, le débordement est estimé dans " + number(f.minutesToOverflow(), 0) + " min.");
        }
        parts.add(switch (f.barrier()) {
            case OPEN -> "La barrière est ouverte.";
            case CLOSED -> "La barrière est fermée.";
            case UNKNOWN -> "L’état de la barrière n’est pas connu.";
        });
        return String.join(" ", parts);
    }

    private static String measure(SituationFacts f) {
        return number(f.levelCm(), 1) + " cm, soit " + number(f.levelPct(), 0) + " % du niveau critique";
    }

    private static String level(AlertLevel l) {
        return SituationFacts.color(l) + switch (l) {
            case GREEN -> " (situation normale)";
            case YELLOW -> " (vigilance)";
            case ORANGE -> " (alerte)";
            case RED -> " (danger)";
        };
    }

    private static String number(double v, int digits) {
        return String.format(Locale.FRENCH, "%." + digits + "f", SituationFacts.round(v, digits));
    }
}
