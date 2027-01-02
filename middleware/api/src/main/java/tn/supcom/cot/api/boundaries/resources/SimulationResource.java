/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : SimulationResource.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.boundaries.resources;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import tn.supcom.cot.api.controllers.commands.SimulationScenario;
import tn.supcom.cot.api.controllers.managers.SimulationManager;
import tn.supcom.cot.api.dto.Requests;

import java.util.Map;

/** Simulation pilotée depuis le back-office (administrateurs). */
@Path("simulation")
@RequestScoped
@RolesAllowed("ADMIN")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class SimulationResource {
    @Inject
    private SimulationManager simulation;

    /**
     * POST /api/simulation/scenario {"scenario": "flash"} -> 202 {scenario, stations: [codes]}.
     * 400 : scénario inconnu ; 503 : aucune station simulée joignable.
     */
    @POST
    @Path("scenario")
    public Response launch(Requests.Scenario req, @Context SecurityContext sc) {
        var scenario = SimulationScenario.parse(req == null ? null : req.scenario());
        var reached = simulation.launch(scenario, sc.getUserPrincipal().getName());
        if (reached.isEmpty()) {
            throw new ServiceUnavailableException("no simulated station reachable (simulator or MQTT broker stopped)");
        }
        return Response.accepted(Map.of("scenario", scenario.id(), "stations", reached)).build();
    }
}
