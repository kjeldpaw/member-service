package dk.wandyhwarang.service;

import dk.wandyhwarang.api.CreateMemberRequest;
import dk.wandyhwarang.api.CreateProfileRequest;
import dk.wandyhwarang.api.Member;
import dk.wandyhwarang.api.MemberStatus;
import dk.wandyhwarang.api.Role;
import dk.wandyhwarang.api.UpdateMemberRequest;
import dk.wandyhwarang.api.UpdateProfileRequest;
import dk.wandyhwarang.entity.ClubEntity;
import dk.wandyhwarang.entity.MemberEntity;
import dk.wandyhwarang.mapper.MemberMapper;
import dk.wandyhwarang.repository.ClubRepository;
import dk.wandyhwarang.repository.MemberRepository;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.unchecked.Unchecked;
import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.jbosslog.JBossLog;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@JBossLog
@RequestScoped
@RequiredArgsConstructor
public class MemberServiceImpl implements MemberService {
    private final MemberAccess memberAccess;
    private final MemberMapper mapper;
    private final MemberRepository repository;
    private final ClubRepository clubRepository;
    private final RegisterService registerService;
    private final Transactions transactions;
    private final MemberLogins logins;

    @WithSession
    @Override
    public Uni<List<Member>> findAll() {
        return memberAccess.findAllVisible().chain(this::map);
    }

    @WithSession
    @Override
    public Uni<Member> findById(UUID id) {
        return memberAccess.findVisible(id)
                .chain(repository::fetchDetails)
                .chain(this::mapWithRole);
    }

    @WithSession
    @Override
    public Uni<Member> findProfile() {
        return memberAccess.profile().chain(this::mapProfile);
    }

    @WithTransaction
    @Override
    public Uni<Member> updateProfile(UpdateProfileRequest request) {
        return memberAccess.profile()
                .invoke(member -> mapper.map(request, member))
                .chain(this::mapProfile);
    }

    /**
     * The caller already has a Keycloak user, so none is created and no Setup Email is sent. The new Member is linked
     * to that user, and gets its id as their own id too.
     */
    @WithTransaction
    @Override
    public Uni<Member> createProfile(CreateProfileRequest request) {
        return memberAccess.caller()
                // Concurrent creates can all pass these checks; the database constraints are the backstop, see persist.
                .call(caller -> repository.findByKeycloakUserId(caller.keycloakUserId())
                        .onItem().ifNotNull().failWith(() -> new AlreadyExistsException(caller.keycloakUserId())))
                .call(caller -> repository.findByEmail(caller.email())
                        .onItem().ifNotNull().failWith(() -> new AlreadyExistsException(caller.email())))
                .chain(caller -> findClubs(request.clubIds())
                        .chain(clubs -> persist(caller.keycloakUserId(), mapper.map(request, caller.email()), clubs)))
                .chain(this::mapProfile);
    }

    /**
     * Creates the Keycloak user first, so the Member can be linked to it and use its id as their own id. The Member
     * is stored, and mapped, in a transaction of its own; if that fails, including its commit, the Keycloak user is
     * removed again on a best-effort basis, so the store failure is what the caller sees. The Setup Email is sent only
     * once the Member is safely stored (ADR 0004), as when a login is given, and the answer says whether it was sent.
     * The Role and the Clubs are checked and found before anything is created, so a forbidden request or an unknown
     * Club never reaches Keycloak. A Role above {@link Role#MEMBER} is assigned before the Member is stored, and a
     * failure to assign it removes the Keycloak user in the same way. Runs in a session but not a transaction.
     */
    @WithSession
    @Override
    public Uni<Member> create(CreateMemberRequest request) {
        if (!request.hasLogin()) {
            return createWithoutLogin(request);
        }
        return memberAccess.requireMayGiveRole(request.role())
                .chain(() -> memberAccess.requireEditableClubs(request.clubIds()))
                .chain(() -> findClubs(request.clubIds()))
                .chain(clubs -> registerService.register(request)
                        .chain(userId -> assignRole(userId, request.role())
                                .chain(() -> transactions.run(() -> persist(UUID.fromString(userId), mapper.map(request), clubs)
                                        .map(mapper::map)))
                                .onFailure().call(() -> registerService.unregister(userId)
                                        .onFailure().invoke(e -> log.warnf(e, "Could not remove Keycloak user %s", userId))
                                        .onFailure().recoverWithNull())
                                .chain(member -> logins.sendSetupEmail(userId).map(member::withSetupEmailSent))))
                .map(member -> memberAccess.seesRoles() ? member.withRole(request.role()) : member);
    }

    /**
     * A Member without a login, an Active one without an email or any Former Member, has no Keycloak user, so none is
     * created and no Setup Email is sent. Nor do they have a Role, so asking for one above {@link Role#MEMBER} is
     * refused. They get a fresh id and no link. A Former Member keeps their email, if any, as a contact address; one
     * another Member has fails as an {@link AlreadyExistsException} when stored.
     */
    private Uni<Member> createWithoutLogin(CreateMemberRequest request) {
        if (request.role() != Role.MEMBER) {
            return Uni.createFrom().failure(new BadRequestException("A Member without a login has no Role"));
        }
        return transactions.run(() -> memberAccess.requireEditableClubs(request.clubIds())
                .chain(() -> findClubs(request.clubIds()))
                .chain(clubs -> persist(UUID.randomUUID(), null, mapper.map(request), clubs))
                .map(mapper::map));
    }

    /**
     * In a session but no transaction: {@link MemberLogins#changeEmail} stores the update in a transaction of its own.
     */
    @WithSession
    @Override
    public Uni<Member> update(UUID id, UpdateMemberRequest request) {
        return memberAccess.findEditable(id)
                .invoke(Unchecked.consumer(member -> {
                    if (MemberLogins.changesEmail(member, request.email()) && memberAccess.isOwn(member)) {
                        throw new ForbiddenException("You may not change your own email: another Admin does that");
                    }
                }))
                .chain(member -> logins.changeEmail(member, request.email(), () -> {
                    mapper.map(request, member);
                    return repository.fetchDetails(member).map(mapper::map);
                }));
    }

    /**
     * A Member without a login has no Role, so changing it is refused.
     */
    @WithSession
    @Override
    public Uni<Member> updateRole(UUID id, Role role) {
        return memberAccess.findForRoleChange(id)
                .invoke(Unchecked.consumer(member -> {
                    if (!member.hasLogin()) {
                        throw new NoRoleWithoutLoginException(id);
                    }
                }))
                .call(member -> registerService.assignRole(member.getKeycloakUserId().toString(), role))
                .chain(repository::fetchDetails)
                .map(member -> mapper.map(member).withRole(role));
    }

    /**
     * The Club is found before the current user's permission for it is checked, so an unknown Club is not found for
     * everyone.
     */
    @WithTransaction
    @Override
    public Uni<Member> addClub(UUID id, UUID clubId) {
        return requireClub(clubId)
                .chain(club -> memberAccess.findForClubChange(id, clubId)
                        .invoke(member -> member.getClubs().add(club)))
                .chain(repository::fetchDetails)
                .map(mapper::map);
    }

    /**
     * The Club is found before the current user's permission for it is checked, so an unknown Club is not found for
     * everyone.
     */
    @WithTransaction
    @Override
    public Uni<Member> removeClub(UUID id, UUID clubId) {
        return requireClub(clubId)
                .chain(() -> memberAccess.findForClubChange(id, clubId))
                .invoke(member -> {
                    if (member.clubIds().equals(Set.of(clubId))) {
                        throw new LastClubException(id);
                    }
                    member.getClubs().removeIf(club -> club.getId().equals(clubId));
                })
                .chain(repository::fetchDetails)
                .map(mapper::map);
    }

    /**
     * The database changes are flushed before the Keycloak user is removed, so a delete that the database refuses
     * never removes the login. If Keycloak fails to remove the login, the request fails and the transaction rolls
     * back, so the Member is never deleted while their login survives. A Member without a login has no Keycloak
     * user to remove.
     */
    @WithTransaction
    @Override
    public Uni<Void> delete(UUID id) {
        return memberAccess.findDeletable(id)
                .call(repository::deleteWithDependents)
                .chain(member -> member.hasLogin()
                        ? registerService.unregister(member.getKeycloakUserId().toString())
                        : Uni.createFrom().voidItem());
    }

    /**
     * The database changes are flushed before the Keycloak user is deleted, so a change the database refuses never
     * deletes the login. If Keycloak fails to delete it, the request fails and the transaction rolls back, so the
     * Member is never Former while their login survives, as for {@link #delete}. A Member without a login has no
     * Keycloak user to delete. The Member's Role is read from Keycloak first, as only Admins may take away a Role above
     * {@link Role#MEMBER}; a Keycloak user that is already gone has none.
     */
    @WithTransaction
    @Override
    public Uni<Member> markFormer(UUID id) {
        return memberAccess.findForMarkFormer(id)
                .invoke(Unchecked.consumer(member -> {
                    if (member.isFormer()) {
                        throw new AlreadyFormerException(id);
                    }
                }))
                .call(member -> member.hasLogin()
                        ? registerService.role(member.getKeycloakUserId().toString())
                                .invoke(memberAccess::requireMayTakeAwayRole)
                        : Uni.createFrom().voidItem())
                .chain(member -> {
                    final var login = member.getKeycloakUserId();
                    member.setStatus(MemberStatus.FORMER);
                    member.setKeycloakUserId(null);
                    return repository.endGuardianLinks(member)
                            .chain(repository::flush)
                            .chain(() -> login == null
                                    ? Uni.createFrom().voidItem()
                                    : registerService.unregister(login.toString()))
                            .replaceWith(member);
                })
                .chain(repository::fetchDetails)
                .map(mapper::map);
    }

    /**
     * In a session but no transaction: {@link MemberLogins#give} stores the link in a transaction of its own.
     */
    @WithSession
    @Override
    public Uni<Member> giveLogin(UUID id, String email) {
        return memberAccess.findEditable(id)
                .chain(member -> logins.give(member, email, this::mapWithRole));
    }

    /**
     * In a session but no transaction: {@link MemberLogins#makeActive} stores the change in a transaction of its own.
     */
    @WithSession
    @Override
    public Uni<Member> makeActive(UUID id, String email) {
        return memberAccess.findEditable(id)
                .invoke(Unchecked.consumer(member -> {
                    if (!member.isFormer()) {
                        throw new AlreadyActiveException(id);
                    }
                }))
                .chain(member -> logins.makeActive(member, email, this::mapWithRole));
    }

    /**
     * A Member without a login has no Keycloak user to send it to, so it is refused. Unlike the Setup Email sent when a
     * login is given, a failure to send fails the request: sending it is all the request does.
     */
    @WithSession
    @Override
    public Uni<Void> sendSetupEmail(UUID id) {
        return memberAccess.findEditable(id)
                .invoke(Unchecked.consumer(member -> {
                    if (!member.hasLogin()) {
                        throw new NoLoginException(id);
                    }
                }))
                .chain(member -> registerService.sendSetupEmail(member.getKeycloakUserId().toString()));
    }

    /**
     * A new Keycloak user already has the lowest Role through the realm's default roles.
     */
    private Uni<Void> assignRole(String userId, Role role) {
        return role == Role.MEMBER ? Uni.createFrom().voidItem() : registerService.assignRole(userId, role);
    }

    /**
     * Maps the Member, with their Role from Keycloak when the current user sees Roles. A Member without a login, or
     * whose Keycloak user is gone, is shown without one.
     */
    private Uni<Member> mapWithRole(MemberEntity entity) {
        final var member = mapper.map(entity);
        if (!memberAccess.seesRoles() || !entity.hasLogin()) {
            return Uni.createFrom().item(member);
        }
        return registerService.role(entity.getKeycloakUserId().toString())
                .map(role -> role.map(member::withRole).orElse(member));
    }

    /**
     * Maps the caller's own Profile, with the Members they look after as Guardian.
     */
    private Uni<Member> mapProfile(MemberEntity profile) {
        return repository.fetchDetails(profile)
                .chain(() -> repository.findLookedAfterBy(profile))
                .map(lookedAfter -> mapper.map(profile)
                        .withLookedAfter(lookedAfter.stream().map(mapper::mapLookedAfter).toList()));
    }

    private Uni<ClubEntity> requireClub(UUID id) {
        return findClubs(Set.of(id)).map(clubs -> clubs.iterator().next());
    }

    private Uni<Set<ClubEntity>> findClubs(Set<UUID> ids) {
        return clubRepository.findByIds(ids).map(clubs -> {
            final var missing = Ids.notIn(ids, clubs.stream().map(ClubEntity::getId).toList());
            if (!missing.isEmpty()) {
                throw new NotFoundException(String.format("Clubs with ids = %s not found", missing));
            }
            return clubs;
        });
    }

    /**
     * Stores a new Member linked to the Keycloak user, with the user's id as their own id.
     */
    private Uni<MemberEntity> persist(UUID keycloakUserId, MemberEntity entity, Set<ClubEntity> clubs) {
        return persist(keycloakUserId, keycloakUserId, entity, clubs);
    }

    /**
     * Stores a new Member with the id, linked to the Keycloak user, or to none when null. Flushes it, so a Member
     * stored meanwhile with the same id, login or email fails here, inside the caller's chain, as an
     * {@link AlreadyExistsException}, and not at commit.
     */
    private Uni<MemberEntity> persist(UUID id, UUID keycloakUserId, MemberEntity entity, Set<ClubEntity> clubs) {
        entity.setId(id);
        entity.setKeycloakUserId(keycloakUserId);
        entity.setClubs(clubs);
        return repository.persistAndFlush(entity)
                .onFailure().transform(failure -> MemberConstraints.translateViolationOrPassThrough(failure, entity))
                .replaceWith(entity);
    }

    /**
     * Fetches the details of the members one at a time, as a reactive session does not allow concurrent use.
     */
    private Uni<List<Member>> map(List<MemberEntity> entities) {
        return Multi.createFrom().iterable(entities)
                .onItem().transformToUniAndConcatenate(repository::fetchDetails)
                .map(mapper::map)
                .collect().asList();
    }
}
