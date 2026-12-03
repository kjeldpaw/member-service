package dk.wandyhwarang;

import dk.wandyhwarang.api.*;
import dk.wandyhwarang.service.GraduationService;
import dk.wandyhwarang.service.GuardianService;
import dk.wandyhwarang.service.MemberService;
import dk.wandyhwarang.service.ReferenceService;
import io.smallrye.mutiny.Uni;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import lombok.RequiredArgsConstructor;
import org.jboss.resteasy.reactive.ResponseStatus;

import java.util.List;
import java.util.UUID;

@Path("/api/v1/members")
@RequestScoped
@RequiredArgsConstructor
public class MemberResource {
    private final MemberService memberService;
    private final ReferenceService referenceService;
    private final GraduationService graduationService;
    private final GuardianService guardianService;

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"member", "admin", "instructor"})
    public Uni<List<Member>> findAll() {
        return memberService.findAll();
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("{id}")
    @RolesAllowed({"member", "admin", "instructor"})
    public Uni<Member> findById(@PathParam("id") UUID id) {
        return memberService.findById(id);
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @ResponseStatus(201)
    public Uni<Member> create(@Valid CreateMemberRequest request) {
        return memberService.create(request);
    }

    /**
     * Updates the Member. A new email changes their login in Keycloak too, which sends an email to verify it. A Former
     * Member's email is only a contact address: it is set as it is, and no email, or a blank one, clears it. Open to
     * those who may edit the Member. 409 if an Active Member has no login, or another Member or Keycloak user has the
     * email.
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}")
    public Uni<Member> update(@PathParam("id") UUID id, @Valid UpdateMemberRequest request) {
        return memberService.update(id, request);
    }

    /**
     * Changes the Member's Role. Only Admins may do this, and not for themselves. 409 if the Member has no login, as no
     * Former Member has.
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed("admin")
    @Path("{id}/role")
    public Uni<Member> updateRole(@PathParam("id") UUID id, @Valid @NotNull UpdateRoleRequest request) {
        return memberService.updateRole(id, request.role());
    }

    @PUT
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/clubs/{clubId}")
    public Uni<Member> addClub(@PathParam("id") UUID id, @PathParam("clubId") UUID clubId) {
        return memberService.addClub(id, clubId);
    }

    @DELETE
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/clubs/{clubId}")
    public Uni<Member> removeClub(@PathParam("id") UUID id, @PathParam("clubId") UUID clubId) {
        return memberService.removeClub(id, clubId);
    }

    /**
     * Deletes the Member entirely, including their Keycloak login. Only Admins may do this: an Instructor removes a
     * Member from their Club instead.
     */
    @DELETE
    @RolesAllowed("admin")
    @Path("{id}")
    public Uni<Void> delete(@PathParam("id") UUID id) {
        return memberService.delete(id);
    }

    /**
     * Marks an Active Member as Former: ends their Guardian links and deletes their login, which takes their Role with
     * it, but keeps their email as a contact address. 409 if the Member is already Former.
     */
    @POST
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/former")
    public Uni<Member> markFormer(@PathParam("id") UUID id) {
        return memberService.markFormer(id);
    }

    /**
     * Gives a Member without a login their own login with the request's email, and sends them the setup email. Open to
     * those who may edit the Member. 409 if the Member already has a login or is a Former Member, or another Member has
     * the email.
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/login")
    public Uni<Member> giveLogin(@PathParam("id") UUID id, @Valid @NotNull GiveLoginRequest request) {
        return memberService.giveLogin(id, request.email());
    }

    /**
     * Makes a Former Member Active again. With an email they are given a login with it and sent the Setup Email, as
     * when a login is given; without one they are Active without a login, and lose the email they had. Open to those
     * who may edit the Member. 409 if the Member is already Active, or another Member or Keycloak user has the email.
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/active")
    public Uni<Member> makeActive(@PathParam("id") UUID id, @Valid MakeActiveRequest request) {
        return memberService.makeActive(id, request == null ? null : request.email());
    }

    /**
     * Makes a Former Member Active again without a login, for a request with no body. See
     * {@link #makeActive(UUID, MakeActiveRequest)}.
     */
    @POST
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/active")
    public Uni<Member> makeActiveWithoutBody(@PathParam("id") UUID id) {
        return memberService.makeActive(id, null);
    }

    /**
     * Sends the Member's Setup Email again, which after setup works as a password reset. Open to those who may edit the
     * Member. 409 if the Member has no login, as no Former Member has, 502 if Keycloak fails, also when the Member's
     * Keycloak user is gone.
     */
    @POST
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/setup-email")
    public Uni<Void> sendSetupEmail(@PathParam("id") UUID id) {
        return memberService.sendSetupEmail(id);
    }

    /**
     * Makes the Member with the request's email a Guardian of this Member. Only an Instructor of the Member's Clubs, or
     * an Admin, may do this. 404 if the Member is outside their Clubs or no Member has the email. 409 if either is a
     * Former Member.
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/guardians")
    @ResponseStatus(201)
    public Uni<Member> linkGuardian(@PathParam("id") UUID id, @Valid @NotNull LinkGuardianRequest request) {
        return guardianService.link(id, request.email());
    }

    /**
     * Ends the guardianship, if there is one. Only an Instructor of the Member's Clubs, or an Admin, may do this.
     */
    @DELETE
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/guardians/{guardianId}")
    public Uni<Member> endGuardian(@PathParam("id") UUID id, @PathParam("guardianId") UUID guardianId) {
        return guardianService.end(id, guardianId);
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/reference")
    @ResponseStatus(201)
    public Uni<Member> createReference(@PathParam("id") UUID id, @Valid CreateReferenceRequest request) {
        return referenceService.create(id, request);
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/reference/{referenceId}")
    public Uni<Member> updateReference(@PathParam("id") UUID id, @PathParam("referenceId") UUID referenceId, @Valid UpdateReferenceRequest reference) {
        return referenceService.update(id, referenceId, reference);
    }

    @DELETE
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/reference/{referenceId}")
    public Uni<Member> deleteReference(@PathParam("id") UUID id, @PathParam("referenceId") UUID referenceId) {
        return referenceService.delete(id, referenceId);
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/graduation")
    @ResponseStatus(201)
    public Uni<Member> createGraduation(@PathParam("id") UUID id, @Valid CreateGraduationRequest request) {
        return graduationService.create(id, request);
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/graduation/{graduationId}")
    public Uni<Member> updateGraduation(@PathParam("id") UUID id, @PathParam("graduationId") UUID graduationId, @Valid UpdateGraduationRequest request) {
        return graduationService.update(id, graduationId, request);
    }

    @DELETE
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({"admin", "instructor"})
    @Path("{id}/graduation/{graduationId}")
    public Uni<Member> deleteGraduation(@PathParam("id") UUID id, @PathParam("graduationId") UUID graduationId) {
        return graduationService.delete(id, graduationId);
    }
}
