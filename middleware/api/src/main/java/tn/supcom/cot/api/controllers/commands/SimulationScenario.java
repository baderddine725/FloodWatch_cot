/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : SimulationScenario.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.commands;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** Scénarios de pluie du simulateur : mêmes noms que {@code SCENARIOS} dans backend/simulator/fwsim/scenarios.py. */
public enum SimulationScenario {
    /** Temps sec : le niveau redescend. */
    CALM,
    /** Pluie faible : jaune. */
    DRIZZLE,
    /** Orage : montée progressive jusqu'au rouge, puis décrue. */
    STORM,
    /** Crue éclair : alerte rouge en moins de 3 minutes (débordement prévu), avant le seuil de 85 %. */
    FLASH,
    /** Capteur de niveau en panne après une minute. */
    FAULT,
    /** Orages, averses et éclaircies en boucle (mode habituel). */
    SEASON;

    /** @return le nom attendu par le simulateur, en minuscules */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** @throws IllegalArgumentException si le scénario est absent ou inconnu */
    public static SimulationScenario parse(String id) {
        return Arrays.stream(values()).filter(s -> s.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("scenario must be one of "
                        + Arrays.stream(values()).map(SimulationScenario::id).collect(Collectors.joining(", "))));
    }
}
