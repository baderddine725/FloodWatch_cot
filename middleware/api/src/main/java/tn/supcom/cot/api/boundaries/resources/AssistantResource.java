/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : AssistantResource.java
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
import jakarta.ws.rs.core.SecurityContext;
import tn.supcom.cot.api.controllers.assistant.AssistantManager;
import tn.supcom.cot.api.dto.ExplanationDto;
import tn.supcom.cot.api.dto.Requests;

/** Assistant de l'opérateur : explique une situation, sans jamais agir sur les stations. */
@Path("assistant")
@RequestScoped
@RolesAllowed({"OPERATOR", "ADMIN"})
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class AssistantResource {
    @Inject
    private AssistantManager assistant;

    /** POST /api/assistant/explain {"station": "underpass-01"} -> {text, source: llm|fallback, facts, generatedAt} */
    @POST
    @Path("explain")
    public ExplanationDto explain(Requests.Explain req, @Context SecurityContext sc) {
        return assistant.explain(req == null ? null : req.station(), sc.getUserPrincipal().getName());
    }
}
