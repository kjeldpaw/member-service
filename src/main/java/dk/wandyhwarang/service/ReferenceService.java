package dk.wandyhwarang.service;

import dk.wandyhwarang.api.CreateReferenceRequest;
import dk.wandyhwarang.api.Member;
import dk.wandyhwarang.api.UpdateReferenceRequest;
import io.smallrye.mutiny.Uni;

import java.util.UUID;

public interface ReferenceService {

    Uni<Member> create(UUID memberId, CreateReferenceRequest request);

    Uni<Member> update(UUID memberId, UUID referenceId, UpdateReferenceRequest reference);

    Uni<Member> delete(UUID memberId, UUID referenceId);

}
