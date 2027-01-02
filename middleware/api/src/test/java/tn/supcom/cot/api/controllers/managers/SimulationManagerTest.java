/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end (tests)
 *  Fichier   : SimulationManagerTest.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.managers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import tn.supcom.cot.api.controllers.commands.CommandFactory;
import tn.supcom.cot.api.controllers.commands.ScenarioCommand;
import tn.supcom.cot.api.controllers.commands.SimulationScenario;
import tn.supcom.cot.api.controllers.commands.StationCommand;
import tn.supcom.cot.api.controllers.repositories.StationRepository;
import tn.supcom.cot.api.entities.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Simulation pilotée : scénarios connus, stations réelles jamais visées, barrière laissée en automatique. */
class SimulationManagerTest {
    private final List<Station> stations = new ArrayList<>();
    private final List<ActuatorCommand> issued = new ArrayList<>();
    private Set<String> unreachable = Set.of();

    private final SimulationManager manager = new SimulationManager(new StationRepository() {
        @Override
        public List<Station> listOrdered() {
            return stations;
        }
    }, new CommandManager() {
        @Override
        public ActuatorCommand issue(Station s, StationCommand cmd, String by, CommandOrigin origin) {
            var c = new ActuatorCommand(s, cmd.actuator(), cmd.value(), origin, by, Instant.now());
            if (unreachable.contains(s.getCode())) c.setStatus(CommandStatus.FAILED);
            issued.add(c);
            return c;
        }
    });

    private Station station(String code, String firmware, boolean online) {
        var s = new Station();
        s.setCode(code);
        s.setFirmware(firmware);
        s.setOnline(online);
        stations.add(s);
        return s;
    }

    @Test
    void onlySimulatedStationsOnlineReceiveTheScenario() {
        var simulated = station("upstream-01", "sim-1.4.0", true);
        station("wadi-01", "sim-1.4.0", true);
        station("esp32-01", "1.3.0", true);         // vraie station
        station("nouvelle-01", null, true);          // firmware encore inconnu : supposée réelle
        station("arretee-01", "sim-1.4.0", false);   // simulée mais hors ligne
        assertEquals(List.of("upstream-01", "wadi-01"), manager.launch(SimulationScenario.FLASH, "admin"));
        assertEquals(2, issued.size(), "rien n'est envoyé aux autres stations");
        var c = issued.get(0);
        assertSame(simulated, c.getStation());
        assertEquals("scenario", c.getActuator());
        assertEquals("flash", c.getValue());
        assertEquals("admin", c.getIssuedBy());
        assertEquals(ControlMode.AUTO, simulated.getControlMode(), "la barrière reste automatique pendant la crue");
    }

    @Test
    void stationsThatCannotBeReachedAreNotReported() {
        station("upstream-01", "sim-1.4.0", true);
        station("wadi-01", "sim-1.4.0", true);
        unreachable = Set.of("wadi-01");
        assertEquals(List.of("upstream-01"), manager.launch(SimulationScenario.CALM, "admin"));
        unreachable = Set.of("upstream-01", "wadi-01");
        assertTrue(manager.launch(SimulationScenario.CALM, "admin").isEmpty());
    }

    @Test
    void scenarioNamesAreThoseOfTheSimulator() {
        // même liste que test_scenario_registry_strategy (backend/simulator/tests/test_station.py)
        var ids = Arrays.stream(SimulationScenario.values()).map(SimulationScenario::id).toList();
        assertEquals(Set.of("storm", "flash", "drizzle", "calm", "fault", "season"), Set.copyOf(ids));
        ids.forEach(id -> assertEquals(id, SimulationScenario.parse(id).id()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "tsunami", "FLASH", "flash "})
    void unknownScenarioIsRejected(String id) {
        var e = assertThrows(IllegalArgumentException.class, () -> SimulationScenario.parse(id));
        assertTrue(e.getMessage().contains("flash"), "le message donne les scénarios possibles");
    }

    @Test
    void manualCommandRouteRefusesScenarios() {
        // cette route passerait la station en MANUAL, et accepterait une vraie station
        assertThrows(IllegalArgumentException.class, () -> CommandFactory.parse("scenario", "flash"));
        assertFalse(new ScenarioCommand(SimulationScenario.FLASH).isSatisfiedBy(new Station()), "relançable");
    }
}
