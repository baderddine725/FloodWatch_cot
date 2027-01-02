/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : SimulationManager.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.managers;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tn.supcom.cot.api.controllers.commands.ScenarioCommand;
import tn.supcom.cot.api.controllers.commands.SimulationScenario;
import tn.supcom.cot.api.controllers.repositories.StationRepository;
import tn.supcom.cot.api.entities.CommandOrigin;
import tn.supcom.cot.api.entities.CommandStatus;
import tn.supcom.cot.api.entities.Station;

import java.util.List;

/**
 * Simulation pilotée : envoie un scénario de pluie aux stations simulées en ligne, jamais aux vraies.
 * <p>Sans transaction propre, volontairement : chaque commande est enregistrée dans la sienne
 * ({@link CommandManager#issue}), avant que la suivante parte. L'acquittement d'une station ne risque donc
 * pas d'arriver pendant que la commande attend encore les autres stations pour être visible en base.</p>
 */
@ApplicationScoped
public class SimulationManager {
    /** Préfixe de la version annoncée par le simulateur dans ses messages de vie (« sim-1.4.0 »). */
    private static final String SIMULATED_FIRMWARE = "sim-";

    private final StationRepository stations;
    private final CommandManager commands;

    /** Requis par CDI (proxy). */
    protected SimulationManager() {
        this(null, null);
    }

    @Inject
    public SimulationManager(StationRepository stations, CommandManager commands) {
        this.stations = stations;
        this.commands = commands;
    }

    /** @return vrai si la station est simulée ; une station qui n'a encore rien annoncé est supposée réelle */
    static boolean isSimulated(Station s) {
        return s.getFirmware() != null && s.getFirmware().startsWith(SIMULATED_FIRMWARE);
    }

    /**
     * Lance un scénario. Le mode de pilotage des stations ne change pas : l'automatisme garde la main
     * sur la barrière pendant la crue.
     *
     * @return les codes des stations à qui la commande est partie (vide : simulateur ou broker arrêté)
     */
    public List<String> launch(SimulationScenario scenario, String username) {
        var command = new ScenarioCommand(scenario);
        return stations.listOrdered().stream()
                .filter(s -> s.isOnline() && isSimulated(s))
                .filter(s -> commands.issue(s, command, username, CommandOrigin.MANUAL).getStatus() != CommandStatus.FAILED)
                .map(Station::getCode).toList();
    }
}
