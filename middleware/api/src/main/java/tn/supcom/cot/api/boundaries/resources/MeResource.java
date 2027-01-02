/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : MeResource.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.boundaries.resources;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import tn.supcom.cot.api.boundaries.security.AuthenticationFilter;
import tn.supcom.cot.api.controllers.managers.PreferencesManager;
import tn.supcom.cot.api.dto.PreferencesDto;
import tn.supcom.cot.iam.security.TokenService;

import java.util.UUID;

/**
 * Données du compte connecté, quel que soit son rôle (jeton exigé par {@link AuthenticationFilter}).
 * Le compte est toujours celui du jeton : aucune route ne prend d'identifiant de compte.
 */
@Path("me")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class MeResource {
    @Inject
    private PreferencesManager preferences;
    @Context
    private HttpServletRequest request;

    /** GET /api/me/preferences -> {favorites, radiusKm} ; sans radiusKm si rien n'a été enregistré. */
    @GET
    @Path("preferences")
    public PreferencesDto read() {
        return preferences.read(account()).orElseThrow(MeResource::unknownAccount);
    }

    /** PUT /api/me/preferences {favorites, radiusKm} -> préférences enregistrées (stations inconnues ignorées). */
    @PUT
    @Path("preferences")
    public PreferencesDto save(PreferencesDto wanted) {
        return preferences.save(account(), wanted).orElseThrow(MeResource::unknownAccount);
    }

    /** Identifiant du compte, et non son nom : un nom libéré peut être repris par quelqu'un d'autre. */
    private UUID account() {
        return UUID.fromString(((TokenService.Claims) request.getAttribute(AuthenticationFilter.CLAIMS_PROPERTY)).subject());
    }

    private static NotAuthorizedException unknownAccount() {
        return new NotAuthorizedException("Bearer realm=\"floodwatch\"");
    }
}
