/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : BulletinResource.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.boundaries.resources;

import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import tn.supcom.cot.api.controllers.managers.BulletinManager;
import tn.supcom.cot.api.dto.BulletinDto;
import tn.supcom.cot.api.dto.Requests;
import tn.supcom.cot.api.entities.Bulletin;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** Bulletins en français et en arabe : lecture publique, rédaction et publication par le personnel. */
@Path("bulletins")
@RequestScoped
@RolesAllowed({"OPERATOR", "ADMIN"})
@Produces(MediaType.APPLICATION_JSON)
public class BulletinResource {
    @Inject
    private BulletinManager bulletins;

    /** GET /api/bulletins : publiés (public) ; ?status=all : brouillons compris (OPERATOR, ADMIN). */
    @GET
    @PermitAll
    public List<BulletinDto> list(@QueryParam("status") String status, @Context SecurityContext sc) {
        if (status == null) return bulletins.published().stream().map(BulletinDto::publicOf).toList();
        if (!status.equals("all")) throw new BadRequestException("status must be all");
        if (sc.getUserPrincipal() == null) throw new NotAuthorizedException("Bearer realm=\"floodwatch\"");
        if (!sc.isUserInRole("OPERATOR") && !sc.isUserInRole("ADMIN")) throw new ForbiddenException("insufficient role");
        return bulletins.all().stream().map(BulletinDto::of).toList();
    }

    /** POST /api/bulletins (sans corps) -> 201, brouillon rédigé d'après l'état des stations. */
    @POST
    public Response prepare(@Context SecurityContext sc) {
        return Response.status(201).entity(BulletinDto.of(bulletins.prepare(sc.getUserPrincipal().getName()))).build();
    }

    /** PUT /api/bulletins/{id} {textFr, textAr} -> brouillon corrigé ; 409 s'il est déjà publié. */
    @PUT
    @Path("{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public BulletinDto edit(@PathParam("id") UUID id, Requests.BulletinTexts texts) {
        return draftOnly(() -> bulletins.edit(id, texts));
    }

    /** POST /api/bulletins/{id}/publish -> bulletin publié ; 409 s'il l'est déjà, 400 si un texte manque. */
    @POST
    @Path("{id}/publish")
    public BulletinDto publish(@PathParam("id") UUID id, @Context SecurityContext sc) {
        return draftOnly(() -> bulletins.publish(id, sc.getUserPrincipal().getName()));
    }

    private static BulletinDto draftOnly(Supplier<Bulletin> action) {
        try {
            return BulletinDto.of(action.get());
        } catch (Bulletin.AlreadyPublishedException e) {
            throw new ClientErrorException(e.getMessage(), Response.Status.CONFLICT);
        }
    }
}
