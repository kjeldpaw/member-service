package dk.wandyhwarang;

import dk.wandyhwarang.api.CreateProfileRequest;
import dk.wandyhwarang.api.GiveLoginRequest;
import dk.wandyhwarang.api.Member;
import dk.wandyhwarang.api.UpdateProfileRequest;
import dk.wandyhwarang.service.GuardianService;
import dk.wandyhwarang.service.MemberService;
import io.smallrye.mutiny.Uni;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import lombok.RequiredArgsConstructor;
import org.jboss.resteasy.reactive.ResponseStatus;

import java.util.UUID;

/**
 * The logged-in person's own Member record, their Profile, and the Profiles of the Members they look after as
 * Guardian (ADR 0005), open to every role.
 */
@Path("/api/v1/profile")
@RequestScoped
@RequiredArgsConstructor
@RolesAllowed({"member", "admin", "instructor"})
public class ProfileResource {
    private final MemberService memberService;
    private final GuardianService guardianService;

    /**
     * The caller's Profile, with the Members they look after as Guardian, or 404 if they have no Member record.
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Member> get() {
        return memberService.findProfile();
    }

    /**
     * Updates the caller's Profile, but not their email or Clubs. 404 if they have no Member record.
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<Member> update(@Valid UpdateProfileRequest request) {
        return memberService.updateProfile(request);
    }

    /**
     * Creates the caller's Member record, linked to the token's subject, which is also its id, and with the token's
     * email. No Keycloak user is created and no setup email is sent, as the caller already has a login.
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public Uni<Member> create(@Valid CreateProfileRequest request) {
        return memberService.createProfile(request);
    }

    /**
     * The Profile of a Member the caller looks after as Guardian. 404 for anyone but the Member's Guardians.
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("looked-after/{id}")
    public Uni<Member> getLookedAfter(@PathParam("id") UUID id) {
        return guardianService.findLookedAfter(id);
    }

    /**
     * Updates the Profile of a Member the caller looks after, as they update their own: not the email or Clubs. 404
     * for anyone but the Member's Guardians.
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("looked-after/{id}")
    public Uni<Member> updateLookedAfter(@PathParam("id") UUID id, @Valid UpdateProfileRequest request) {
        return guardianService.updateLookedAfter(id, request);
    }

    /**
     * Gives a Member the caller looks after, who has no login, their own login with the request's email, and sends
     * them the setup email. 404 for anyone but the Member's Guardians; 409 if the Member already has a login or another
     * Member has the email.
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("looked-after/{id}/login")
    public Uni<Member> giveLookedAfterLogin(@PathParam("id") UUID id, @Valid @NotNull GiveLoginRequest request) {
        return guardianService.giveLogin(id, request.email());
    }
}
