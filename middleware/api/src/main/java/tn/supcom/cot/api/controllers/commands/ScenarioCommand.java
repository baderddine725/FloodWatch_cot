/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : ScenarioCommand.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.commands;

import tn.supcom.cot.api.entities.Station;

/**
 * Changement de scénario de pluie d'une station SIMULÉE. Emprunte le topic des commandes ({@code …/cmd}),
 * donc les droits du broker et le relais Node-RED ne changent pas.
 * <p>Volontairement absente de {@link CommandFactory} : la route des commandes manuelles la refuse, car elle
 * ferait passer la station en mode MANUAL et la barrière ne se fermerait plus toute seule.</p>
 */
public record ScenarioCommand(SimulationScenario scenario) implements StationCommand {
    public ScenarioCommand {
        if (scenario == null) throw new IllegalArgumentException("scenario required");
    }

    @Override
    public String actuator() {
        return "scenario";
    }

    @Override
    public String value() {
        return scenario.id();
    }

    /** Toujours faux : la station ne publie pas son scénario, et relancer le même le fait repartir du début. */
    @Override
    public boolean isSatisfiedBy(Station s) {
        return false;
    }
}
