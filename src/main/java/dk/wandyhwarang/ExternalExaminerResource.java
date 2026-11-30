package dk.wandyhwarang;

import dk.wandyhwarang.api.ExternalExaminer;
import dk.wandyhwarang.api.ExternalExaminerRequest;
import dk.wandyhwarang.service.ExternalExaminerService;
import io.smallrye.mutiny.Uni;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import lombok.RequiredArgsConstructor;
import org.jboss.resteasy.reactive.ResponseStatus;

import java.util.List;
import java.util.UUID;

/**
 * External Examiners: people outside Wandy Hwa Rang who can examine Graduations but are not Members (ADR 0006). Only
 * Admins manage them.
 */
@Path("/api/v1/external-examiners")
@RequestScoped
@RequiredArgsConstructor
@RolesAllowed("admin")
public class ExternalExaminerResource {
    private final ExternalExaminerService service;

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Uni<List<ExternalExaminer>> findAll() {
        return service.findAll();
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("{id}")
    public Uni<ExternalExaminer> findById(@PathParam("id") UUID id) {
        return service.findById(id);
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public Uni<ExternalExaminer> create(@Valid @NotNull ExternalExaminerRequest request) {
        return service.create(request);
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("{id}")
    public Uni<ExternalExaminer> update(@PathParam("id") UUID id, @Valid @NotNull ExternalExaminerRequest request) {
        return service.update(id, request);
    }

    @DELETE
    @Path("{id}")
    public Uni<Void> delete(@PathParam("id") UUID id) {
        return service.delete(id);
    }
}
