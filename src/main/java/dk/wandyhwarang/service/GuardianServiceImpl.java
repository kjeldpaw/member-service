package dk.wandyhwarang.service;

import dk.wandyhwarang.api.Member;
import dk.wandyhwarang.api.UpdateProfileRequest;
import dk.wandyhwarang.mapper.MemberMapper;
import dk.wandyhwarang.repository.MemberRepository;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.unchecked.Unchecked;
import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotFoundException;
import lombok.RequiredArgsConstructor;

import java.util.UUID;

@RequestScoped
@RequiredArgsConstructor
public class GuardianServiceImpl implements GuardianService {
    private final MemberAccess memberAccess;
    private final MemberMapper mapper;
    private final MemberRepository repository;
    private final MemberLogins logins;

    /**
     * The Member is found before the Guardian, so a Member the current user may not see is not found whatever the
     * email. A Former Member is neither looked after by a Guardian nor a Guardian (ADR 0007).
     */
    @WithTransaction
    @Override
    public Uni<Member> link(UUID id, String email) {
        return memberAccess.findForGuardianChange(id)
                .invoke(Unchecked.consumer(member -> {
                    if (member.isFormer()) {
                        throw new FormerMemberException(member.getId(), "they have no Guardian");
                    }
                }))
                .chain(repository::fetchDetails)
                .chain(member -> repository.findByEmail(email)
                        .onItem().ifNull().failWith(() -> new NotFoundException(
                                String.format("Member with email = %s not found", email)))
                        .map(Unchecked.function(guardian -> {
                            if (guardian.getId().equals(member.getId())) {
                                throw new BadRequestException("A Member can't be their own Guardian");
                            }
                            if (guardian.isFormer()) {
                                throw new FormerMemberException(guardian.getId(), "they are no Guardian");
                            }
                            member.getGuardians().add(guardian);
                            return member;
                        })))
                .map(mapper::map);
    }

    @WithTransaction
    @Override
    public Uni<Member> end(UUID id, UUID guardianId) {
        return memberAccess.findForGuardianChange(id)
                .chain(repository::fetchDetails)
                .invoke(member -> member.getGuardians().removeIf(guardian -> guardian.getId().equals(guardianId)))
                .map(mapper::map);
    }

    @WithSession
    @Override
    public Uni<Member> findLookedAfter(UUID id) {
        return memberAccess.findLookedAfter(id)
                .chain(repository::fetchDetails)
                .map(mapper::map);
    }

    @WithTransaction
    @Override
    public Uni<Member> updateLookedAfter(UUID id, UpdateProfileRequest request) {
        return memberAccess.findLookedAfter(id)
                .invoke(member -> mapper.map(request, member))
                .chain(repository::fetchDetails)
                .map(mapper::map);
    }

    /**
     * In a session but no transaction: {@link MemberLogins#give} stores the link in a transaction of its own.
     */
    @WithSession
    @Override
    public Uni<Member> giveLogin(UUID id, String email) {
        return memberAccess.findLookedAfter(id)
                .chain(member -> logins.give(member, email, linked -> Uni.createFrom().item(mapper.map(linked))));
    }
}
