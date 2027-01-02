/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end (tests)
 *  Fichier   : Situations.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.assistant;

import tn.supcom.cot.api.controllers.alerting.AlertLevel;
import tn.supcom.cot.api.entities.BarrierState;
import tn.supcom.cot.api.entities.Station;

import java.time.Instant;
import java.util.List;

import static tn.supcom.cot.api.controllers.alerting.AlertLevel.*;
import static tn.supcom.cot.api.entities.BarrierState.*;

/** Les 20 situations sur lesquelles l'assistant est évalué. */
final class Situations {
    static final Instant NOW = Instant.parse("2027-01-02T12:00:00Z");

    private Situations() {
    }

    static Station station(AlertLevel level, Double cm, Double pct, Double slope, Double rain, Double overflow,
                           BarrierState barrier, String reasons) {
        var s = new Station();
        s.setCode("upstream-01");
        s.setName("Oued Ariana 42");
        s.setAlertLevel(level);
        s.setLevelCm(cm);
        s.setLevelPct(pct);
        s.setSlopeCmPerMin(slope);
        s.setRain(rain);
        s.setMinutesToOverflow(overflow);
        s.setBarrier(barrier);
        s.setAlertReasons(reasons);
        s.setOnline(true);
        s.setLastMeasurementAt(NOW.minusSeconds(5));
        return s;
    }

    private static Station silent(Station s, long minutes) {
        s.setOnline(false);
        s.setLastMeasurementAt(NOW.minusSeconds(60 * minutes + 20));
        return s;
    }

    private static Station faulty(Station s, long minutes) {
        s.setSensorFault(true);
        s.setLastMeasurementAt(NOW.minusSeconds(60 * minutes + 20));
        return s;
    }

    static List<Station> all() {
        var never = new Station();
        never.setCode("nouvelle-01");
        var neverOnline = new Station();
        neverOnline.setCode("nouvelle-02");
        neverOnline.setOnline(true);
        return List.of(
                station(GREEN, 0.0, 0.0, 0.0, 0.0, null, OPEN, ""),
                station(GREEN, 1.24, 6.2, 0.01, 0.0, null, OPEN, null),
                station(GREEN, 4.85, 24.25, -0.35, 0.0, null, OPEN, ""),
                station(YELLOW, 1.46, 7.3, 1.2, 1.0, 15.4, OPEN, "pluie détectée (100 %)"),
                station(YELLOW, 6.5, 32.5, 0.04, 0.35, null, OPEN, "niveau 33 % du seuil critique ; pluie détectée (35 %)"),
                station(YELLOW, 7.05, 35.25, -0.9, 0.0, null, OPEN, "niveau 35 % du seuil critique"),
                station(ORANGE, 4.4, 22.0, 3.6, 1.0, 4.3, OPEN, "pluie détectée (100 %) ; montée rapide (3.6 cm/min)"),
                station(ORANGE, 12.9, 64.5, 0.2, 0.15, 35.5, OPEN, "niveau 65 % du seuil critique ; pluie détectée (15 %)"),
                station(ORANGE, 13.3, 66.5, -0.55, 0.0, null, OPEN, "niveau 67 % du seuil critique"),
                station(RED, 6.5, 32.5, 5.3, 1.0, 2.6, CLOSED, "niveau 33 % du seuil critique ; pluie détectée (100 %) ; montée rapide (5.3 cm/min) ; débordement prévu dans 2.6 min"),
                station(RED, 17.8, 89.0, 0.75, 0.9, 2.93, CLOSED, "niveau 89 % du seuil critique ; pluie détectée (90 %) ; débordement prévu dans 2.9 min"),
                station(RED, 19.6, 98.0, 1.1, 0.9, 0.36, CLOSED, "niveau 98 % du seuil critique ; débordement prévu dans 0.4 min"),
                station(RED, 21.4, 107.0, 0.0, 0.5, 0.0, CLOSED, "niveau 107 % du seuil critique ; pluie détectée (50 %)"),
                station(RED, 12.5, 62.5, -1.4, 0.0, null, CLOSED, "niveau 63 % du seuil critique ; maintien rouge : niveau encore au-dessus du seuil orange"),
                station(RED, 9.1, 45.5, -1.4, 0.0, null, CLOSED, "niveau 46 % du seuil critique ; maintien rouge : temporisation de réouverture (12/60 s)"),
                station(RED, 18.2, 91.0, 0.3, 0.2, 6.0, OPEN, "niveau 91 % du seuil critique"),
                silent(station(RED, 17.0, 85.0, 2.2, 0.9, 1.4, CLOSED, "débordement prévu dans 1.4 min"), 12),
                silent(station(GREEN, 2.0, 10.0, 0.0, 0.0, null, UNKNOWN, ""), 4320),
                faulty(station(YELLOW, 7.7, 38.5, 0.8, 0.6, 16.0, OPEN, "niveau 39 % du seuil critique"), 3),
                never);
    }
}
