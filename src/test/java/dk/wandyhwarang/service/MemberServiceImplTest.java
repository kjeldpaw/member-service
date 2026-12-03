package dk.wandyhwarang.service;

import dk.wandyhwarang.TestData;
import dk.wandyhwarang.api.Address;
import dk.wandyhwarang.api.CreateMemberRequest;
import dk.wandyhwarang.api.Member;
import dk.wandyhwarang.api.MemberStatus;
import dk.wandyhwarang.api.Role;
import dk.wandyhwarang.api.UpdateMemberRequest;
import dk.wandyhwarang.entity.ClubEntity;
import dk.wandyhwarang.entity.MemberEntity;
import dk.wandyhwarang.mapper.MemberMapper;
import dk.wandyhwarang.repository.ClubRepository;
import dk.wandyhwarang.repository.MemberRepository;
import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MemberServiceImplTest {
    /**
     * A login whose username is its verified email, as Keycloak holds it before an email change.
     */
    private static final KeycloakLogin KIM = new KeycloakLogin("kim@example.com", "kim@example.com", true);

    @Mock
    MemberAccess memberAccess;
    @Mock
    MemberMapper mapper;
    @Mock
    MemberRepository repository;
    @Mock
    ClubRepository clubRepository;
    @Mock
    RegisterService registerService;

    MemberServiceImpl service;
    /**
     * Fails the next commit when set, after the work in the transaction has succeeded.
     */
    RuntimeException commitFailure;
    /**
     * Whether work is running in a transaction that has not yet committed.
     */
    boolean inTransaction;
    ClubEntity club;
    Member dto;

    @BeforeEach
    void setUp() {
        final var transactions = new Transactions() {
            @Override
            public <T> Uni<T> run(Supplier<Uni<T>> work) {
                inTransaction = true;
                return work.get()
                        .eventually(() -> inTransaction = false)
                        .chain(result -> commitFailure == null
                                ? Uni.createFrom().item(result)
                                : Uni.createFrom().failure(commitFailure));
            }
        };
        service = new MemberServiceImpl(memberAccess, mapper, repository, clubRepository, registerService,
                transactions, new MemberLogins(repository, registerService, transactions));
        club = TestData.club();
        dto = TestData.member();
        lenient().when(repository.fetchDetails(any())).thenAnswer(invocation -> Uni.createFrom().item(invocation.<MemberEntity>getArgument(0)));
        lenient().when(mapper.map(any(MemberEntity.class))).thenReturn(dto);
        lenient().when(memberAccess.requireMayGiveRole(any())).thenReturn(Uni.createFrom().voidItem());
    }

    private CreateMemberRequest createRequest() {
        return createRequest(Set.of(club.getId()));
    }

    private static CreateMemberRequest createRequest(Set<UUID> clubIds) {
        return createRequest(clubIds, null);
    }

    private static CreateMemberRequest createRequest(Set<UUID> clubIds, Role role) {
        return createRequest(clubIds, role, "kim@example.com");
    }

    private static CreateMemberRequest createRequest(Set<UUID> clubIds, Role role, String email) {
        return CreateMemberRequest.builder()
                .firstName("Kim")
                .lastName("Lee")
                .address(new Address("Main Street 1", "Aarhus", "8000"))
                .phone(Optional.empty())
                .email(email)
                .dateOfBirth(Optional.empty())
                .clubIds(clubIds)
                .role(role)
                .build();
    }

    /**
     * Stubs a create of the request that gets as far as storing the Member.
     */
    private String stubCreate(CreateMemberRequest request) {
        final var userId = UUID.randomUUID().toString();
        when(memberAccess.requireEditableClubs(request.clubIds())).thenReturn(Uni.createFrom().voidItem());
        when(clubRepository.findByIds(request.clubIds())).thenReturn(Uni.createFrom().item(Set.of(club)));
        when(registerService.register(request)).thenReturn(Uni.createFrom().item(userId));
        lenient().when(mapper.map(request)).thenReturn(new MemberEntity());
        lenient().when(repository.persistAndFlush(any(MemberEntity.class))).thenAnswer(invocation -> Uni.createFrom().item(invocation.<MemberEntity>getArgument(0)));
        lenient().when(registerService.sendSetupEmail(userId)).thenReturn(Uni.createFrom().voidItem());
        return userId;
    }

    @Test
    void findAllReturnsVisibleMembers() {
        final var members = List.of(TestData.member(club), TestData.member(club));
        when(memberAccess.findAllVisible()).thenReturn(Uni.createFrom().item(members));

        final var result = service.findAll().await().indefinitely();

        assertEquals(List.of(dto, dto), result);
        verify(repository, times(2)).fetchDetails(any());
    }

    @Test
    void findByIdOnlyReturnsVisibleMembers() {
        final var id = UUID.randomUUID();
        when(memberAccess.findVisible(id)).thenReturn(Uni.createFrom().failure(new NotFoundException()));

        assertThrows(NotFoundException.class, () -> service.findById(id).await().indefinitely());
        verify(mapper, never()).map(any(MemberEntity.class));
    }

    @Test
    void createRegistersInKeycloakPersistsAndSendsSetupEmail() {
        final var userId = UUID.randomUUID();
        final var entity = new MemberEntity();
        final var request = createRequest();
        when(memberAccess.requireEditableClubs(Set.of(club.getId()))).thenReturn(Uni.createFrom().voidItem());
        when(registerService.register(request)).thenReturn(Uni.createFrom().item(userId.toString()));
        when(clubRepository.findByIds(Set.of(club.getId()))).thenReturn(Uni.createFrom().item(Set.of(club)));
        when(mapper.map(request)).thenReturn(entity);
        when(repository.persistAndFlush(any(MemberEntity.class))).thenAnswer(invocation -> Uni.createFrom().item(invocation.<MemberEntity>getArgument(0)));
        when(registerService.sendSetupEmail(userId.toString())).thenReturn(Uni.createFrom().voidItem());

        final var result = service.create(request).await().indefinitely();

        assertEquals(dto.withSetupEmailSent(true), result);
        assertEquals(userId, entity.getId());
        assertEquals(Set.of(club), entity.getClubs());
        verify(registerService).sendSetupEmail(userId.toString());
        verify(registerService, never()).unregister(anyString());
    }

    @Test
    void createSendsTheSetupEmailOnlyOnceTheMemberIsCommitted() {
        final var request = createRequest();
        final var userId = stubCreate(request);
        when(registerService.sendSetupEmail(userId)).thenAnswer(invocation -> inTransaction
                ? Uni.createFrom().failure(new AssertionError("Setup Email sent before commit"))
                : Uni.createFrom().voidItem());

        assertEquals(Optional.of(true), service.create(request).await().indefinitely().setupEmailSent());
        verify(registerService).sendSetupEmail(userId);
    }

    @Test
    void createRemovesKeycloakUserAndSendsNoSetupEmailWhenTheCommitFails() {
        final var request = createRequest();
        final var userId = stubCreate(request);
        when(registerService.unregister(userId)).thenReturn(Uni.createFrom().voidItem());
        commitFailure = new IllegalStateException("Commit failed");

        assertThrows(IllegalStateException.class, () -> service.create(request).await().indefinitely());
        verify(registerService).unregister(userId);
        verify(registerService, never()).sendSetupEmail(anyString());
    }

    @Test
    void createInForbiddenClubNeverReachesKeycloak() {
        final var request = createRequest();
        when(memberAccess.requireEditableClubs(Set.of(club.getId()))).thenReturn(Uni.createFrom().failure(new ForbiddenException()));

        assertThrows(ForbiddenException.class, () -> service.create(request).await().indefinitely());
        verifyNoInteractions(registerService, clubRepository);
    }

    @Test
    void createInUnknownClubIsNotFoundAndNeverReachesKeycloak() {
        final var unknown = UUID.randomUUID();
        final var request = createRequest(Set.of(club.getId(), unknown));
        when(memberAccess.requireEditableClubs(request.clubIds())).thenReturn(Uni.createFrom().voidItem());
        when(clubRepository.findByIds(request.clubIds())).thenReturn(Uni.createFrom().item(Set.of(club)));

        final var failure = assertThrows(NotFoundException.class, () -> service.create(request).await().indefinitely());
        assertEquals(String.format("Clubs with ids = [%s] not found", unknown), failure.getMessage());
        verifyNoInteractions(registerService);
    }

    @Test
    void createRemovesKeycloakUserWhenPersistingFails() {
        final var userId = UUID.randomUUID().toString();
        final var request = createRequest();
        when(memberAccess.requireEditableClubs(Set.of(club.getId()))).thenReturn(Uni.createFrom().voidItem());
        when(clubRepository.findByIds(Set.of(club.getId()))).thenReturn(Uni.createFrom().item(Set.of(club)));
        when(registerService.register(request)).thenReturn(Uni.createFrom().item(userId));
        when(mapper.map(request)).thenReturn(new MemberEntity());
        when(repository.persistAndFlush(any(MemberEntity.class))).thenReturn(Uni.createFrom().failure(new IllegalStateException("Database down")));
        when(registerService.unregister(userId)).thenReturn(Uni.createFrom().voidItem());

        assertThrows(IllegalStateException.class, () -> service.create(request).await().indefinitely());
        verify(registerService).unregister(userId);
        verify(registerService, never()).sendSetupEmail(anyString());
    }

    /**
     * Stubs giving a login to a Member without one, up to storing the link.
     */
    private MemberEntity stubGiveLogin(String email, String userId) {
        final var member = TestData.member(club);
        member.setKeycloakUserId(null);
        member.setEmail(null);
        when(memberAccess.findEditable(member.getId())).thenReturn(Uni.createFrom().item(member));
        when(repository.findByEmail(email)).thenReturn(Uni.createFrom().nullItem());
        when(registerService.register(email, member.getFirstName(), member.getLastName())).thenReturn(Uni.createFrom().item(userId));
        lenient().when(registerService.unregister(userId)).thenReturn(Uni.createFrom().voidItem());
        return member;
    }

    @Test
    void giveLoginRemovesKeycloakUserWhenStoringTheLinkFails() {
        final var userId = UUID.randomUUID().toString();
        final var member = stubGiveLogin("kim@example.com", userId);
        when(repository.flush()).thenReturn(Uni.createFrom().failure(new IllegalStateException("Database down")));

        assertThrows(IllegalStateException.class,
                () -> service.giveLogin(member.getId(), "kim@example.com").await().indefinitely());
        verify(registerService).unregister(userId);
        verify(registerService, never()).sendSetupEmail(anyString());
    }

    @Test
    void giveLoginIsAConflictAndRemovesKeycloakUserWhenAnotherMemberMeanwhileGotTheEmail() {
        final var userId = UUID.randomUUID().toString();
        final var member = stubGiveLogin("kim@example.com", userId);
        when(repository.flush()).thenReturn(Uni.createFrom().failure(
                new ConstraintViolationException("duplicate key", new SQLException("duplicate key", "23505"),
                        MemberConstraints.EMAIL)));

        final var failure = assertThrows(AlreadyExistsException.class,
                () -> service.giveLogin(member.getId(), "kim@example.com").await().indefinitely());
        assertEquals("A person with email kim@example.com already exists", failure.getMessage());
        verify(registerService).unregister(userId);
    }

    @Test
    void giveLoginRemovesKeycloakUserWhenTheCommitFails() {
        final var userId = UUID.randomUUID().toString();
        final var member = stubGiveLogin("kim@example.com", userId);
        when(repository.flush()).thenReturn(Uni.createFrom().voidItem());
        commitFailure = new IllegalStateException("Commit failed");

        assertThrows(IllegalStateException.class,
                () -> service.giveLogin(member.getId(), "kim@example.com").await().indefinitely());
        verify(registerService).unregister(userId);
        verify(registerService, never()).sendSetupEmail(anyString());
    }

    @Test
    void giveLoginRemovesKeycloakUserWhenReadingTheRoleForAnAdminFails() {
        final var userId = UUID.randomUUID().toString();
        final var member = stubGiveLogin("kim@example.com", userId);
        when(repository.flush()).thenReturn(Uni.createFrom().voidItem());
        when(memberAccess.seesRoles()).thenReturn(true);
        when(registerService.role(userId)).thenReturn(Uni.createFrom().failure(new RegisterException(500, "Keycloak down")));

        assertThrows(RegisterException.class,
                () -> service.giveLogin(member.getId(), "kim@example.com").await().indefinitely());
        verify(registerService).unregister(userId);
        verify(registerService, never()).sendSetupEmail(anyString());
    }

    @Test
    void giveLoginLinksTheMemberAndSendsTheSetupEmail() {
        final var userId = UUID.randomUUID().toString();
        final var member = stubGiveLogin("kim@example.com", userId);
        when(repository.flush()).thenReturn(Uni.createFrom().voidItem());
        when(registerService.sendSetupEmail(userId)).thenReturn(Uni.createFrom().voidItem());

        final var result = service.giveLogin(member.getId(), "kim@example.com").await().indefinitely();

        assertEquals(Optional.of(true), result.setupEmailSent());
        assertEquals(UUID.fromString(userId), member.getKeycloakUserId());
        assertEquals("kim@example.com", member.getEmail());
        verify(registerService).sendSetupEmail(userId);
        verify(registerService, never()).unregister(anyString());
    }

    @Test
    void giveLoginKeepsTheLoginAndSaysTheSetupEmailWasNotSentWhenItFails() {
        final var userId = UUID.randomUUID().toString();
        final var member = stubGiveLogin("kim@example.com", userId);
        when(repository.flush()).thenReturn(Uni.createFrom().voidItem());
        when(registerService.sendSetupEmail(userId)).thenReturn(Uni.createFrom().failure(new RegisterException(500, "No SMTP server")));

        final var result = service.giveLogin(member.getId(), "kim@example.com").await().indefinitely();

        assertEquals(Optional.of(false), result.setupEmailSent());
        assertEquals(UUID.fromString(userId), member.getKeycloakUserId());
        assertEquals("kim@example.com", member.getEmail());
        verify(registerService, never()).unregister(anyString());
    }

    @Test
    void createIsAConflictAndRemovesKeycloakUserWhenTheDatabaseAlreadyHasTheEmail() {
        final var userId = UUID.randomUUID().toString();
        final var request = createRequest();
        final var entity = new MemberEntity();
        entity.setEmail("kim@example.com");
        when(memberAccess.requireEditableClubs(Set.of(club.getId()))).thenReturn(Uni.createFrom().voidItem());
        when(clubRepository.findByIds(Set.of(club.getId()))).thenReturn(Uni.createFrom().item(Set.of(club)));
        when(registerService.register(request)).thenReturn(Uni.createFrom().item(userId));
        when(mapper.map(request)).thenReturn(entity);
        when(repository.persistAndFlush(any(MemberEntity.class))).thenReturn(Uni.createFrom().failure(
                new ConstraintViolationException("duplicate key", new SQLException("duplicate key", "23505"),
                        MemberConstraints.EMAIL)));
        when(registerService.unregister(userId)).thenReturn(Uni.createFrom().voidItem());

        final var failure = assertThrows(AlreadyExistsException.class,
                () -> service.create(request).await().indefinitely());
        assertEquals("A person with email kim@example.com already exists", failure.getMessage());
        verify(registerService).unregister(userId);
    }

    @Test
    void createFailsWithPersistFailureEvenWhenRemovingKeycloakUserFails() {
        final var userId = UUID.randomUUID().toString();
        final var request = createRequest();
        when(memberAccess.requireEditableClubs(Set.of(club.getId()))).thenReturn(Uni.createFrom().voidItem());
        when(clubRepository.findByIds(Set.of(club.getId()))).thenReturn(Uni.createFrom().item(Set.of(club)));
        when(registerService.register(request)).thenReturn(Uni.createFrom().item(userId));
        when(mapper.map(request)).thenReturn(new MemberEntity());
        when(repository.persistAndFlush(any(MemberEntity.class))).thenReturn(Uni.createFrom().failure(new IllegalStateException("Database down")));
        when(registerService.unregister(userId)).thenReturn(Uni.createFrom().failure(new RegisterException(500, "Keycloak down")));

        assertThrows(IllegalStateException.class, () -> service.create(request).await().indefinitely());
    }

    @Test
    void deleteFailsWhenKeycloakUserCannotBeRemoved() {
        final var entity = TestData.member(club);
        when(memberAccess.findDeletable(entity.getId())).thenReturn(Uni.createFrom().item(entity));
        when(repository.deleteWithDependents(entity)).thenReturn(Uni.createFrom().voidItem());
        when(registerService.unregister(entity.getKeycloakUserId().toString())).thenReturn(Uni.createFrom().failure(new RegisterException(500, "Keycloak down")));

        assertThrows(RegisterException.class, () -> service.delete(entity.getId()).await().indefinitely());
    }

    /**
     * Stubs marking the Member Former as far as deleting their Keycloak user, which answers with the given result.
     */
    private void stubMarkFormer(MemberEntity entity, Uni<Void> unregistered) {
        when(memberAccess.findForMarkFormer(entity.getId())).thenReturn(Uni.createFrom().item(entity));
        when(registerService.role(entity.getKeycloakUserId().toString())).thenReturn(Uni.createFrom().item(Optional.of(Role.MEMBER)));
        when(repository.endGuardianLinks(entity)).thenReturn(Uni.createFrom().voidItem());
        when(repository.flush()).thenAnswer(invocation -> {
            // The database must already hold the Former Member without a login when it is flushed
            assertEquals(MemberStatus.FORMER, entity.getStatus());
            assertNull(entity.getKeycloakUserId());
            return Uni.createFrom().voidItem();
        });
        when(registerService.unregister(entity.getId().toString())).thenReturn(unregistered);
    }

    @Test
    void markFormerFlushesTheDatabaseBeforeDeletingTheKeycloakUser() {
        final var entity = TestData.member(club);
        stubMarkFormer(entity, Uni.createFrom().voidItem());

        service.markFormer(entity.getId()).await().indefinitely();

        final var order = inOrder(repository, registerService);
        order.verify(repository).endGuardianLinks(entity);
        order.verify(repository).flush();
        order.verify(registerService).unregister(entity.getId().toString());
    }

    @Test
    void markFormerFailsWhenTheKeycloakUserCannotBeDeleted() {
        final var entity = TestData.member(club);
        stubMarkFormer(entity, Uni.createFrom().failure(new RegisterException(500, "Keycloak down")));

        assertThrows(RegisterException.class, () -> service.markFormer(entity.getId()).await().indefinitely());
    }

    @Test
    void createSucceedsWhenSetupEmailFails() {
        final var userId = UUID.randomUUID().toString();
        final var request = createRequest();
        when(memberAccess.requireEditableClubs(Set.of(club.getId()))).thenReturn(Uni.createFrom().voidItem());
        when(registerService.register(request)).thenReturn(Uni.createFrom().item(userId));
        when(clubRepository.findByIds(Set.of(club.getId()))).thenReturn(Uni.createFrom().item(Set.of(club)));
        when(mapper.map(request)).thenReturn(new MemberEntity());
        when(repository.persistAndFlush(any(MemberEntity.class))).thenAnswer(invocation -> Uni.createFrom().item(invocation.<MemberEntity>getArgument(0)));
        when(registerService.sendSetupEmail(userId)).thenReturn(Uni.createFrom().failure(new RuntimeException("No SMTP server")));

        final var created = service.create(request).await().indefinitely();

        assertEquals(Optional.of(false), created.setupEmailSent());
        assertEquals(dto.id(), created.id());
        verify(registerService, never()).unregister(anyString());
    }

    @Test
    void updateAppliesRequestToEditableMember() {
        final var entity = TestData.member(club);
        final var request = UpdateMemberRequest.builder().firstName("Sam").build();
        when(memberAccess.findEditable(entity.getId())).thenReturn(Uni.createFrom().item(entity));

        assertSame(dto, service.update(entity.getId(), request).await().indefinitely());
        verify(mapper).map(request, entity);
    }

    /**
     * Stubs an update of a Member with a login, whose Keycloak user had the login before, to the new email.
     */
    private MemberEntity stubEmailChange(String email, KeycloakLogin before) {
        final var member = TestData.member(club);
        member.setEmail(before.email());
        member.setKeycloakUserId(UUID.randomUUID());
        final var userId = member.getKeycloakUserId().toString();
        when(memberAccess.findEditable(member.getId())).thenReturn(Uni.createFrom().item(member));
        lenient().when(repository.findByEmail(email)).thenReturn(Uni.createFrom().nullItem());
        lenient().when(registerService.changeEmail(userId, email)).thenReturn(Uni.createFrom().item(before));
        lenient().when(registerService.restoreLogin(userId, before)).thenReturn(Uni.createFrom().voidItem());
        lenient().when(registerService.sendVerifyEmail(userId)).thenAnswer(invocation -> inTransaction
                ? Uni.createFrom().failure(new IllegalStateException("Sent before the commit"))
                : Uni.createFrom().voidItem());
        return member;
    }

    private static UpdateMemberRequest updateRequest(String email) {
        return UpdateMemberRequest.builder().firstName("Sam").email(email).build();
    }

    @Test
    void updateChangesTheEmailAndSendsTheEmailToVerifyItOnceCommitted() {
        final var member = stubEmailChange("sam@example.com", KIM);
        final var request = updateRequest("sam@example.com");
        when(repository.flush()).thenReturn(Uni.createFrom().voidItem());

        assertSame(dto, service.update(member.getId(), request).await().indefinitely());
        assertEquals("sam@example.com", member.getEmail());
        verify(mapper).map(request, member);
        verify(registerService).sendVerifyEmail(member.getKeycloakUserId().toString());
        verify(registerService, never()).restoreLogin(anyString(), any());
    }

    @Test
    void updateNeverReachesTheDatabaseWhenKeycloakRefusesTheEmail() {
        final var member = stubEmailChange("sam@example.com", KIM);
        when(registerService.changeEmail(member.getKeycloakUserId().toString(), "sam@example.com"))
                .thenReturn(Uni.createFrom().failure(new AlreadyExistsException("sam@example.com")));

        assertThrows(AlreadyExistsException.class,
                () -> service.update(member.getId(), updateRequest("sam@example.com")).await().indefinitely());
        assertEquals("kim@example.com", member.getEmail());
        verify(mapper, never()).map(any(UpdateMemberRequest.class), any(MemberEntity.class));
        verify(repository, never()).flush();
        verify(registerService, never()).sendVerifyEmail(anyString());
    }

    @Test
    void updateGivesTheKeycloakUserTheirLoginBackWhenTheCommitFails() {
        final var member = stubEmailChange("sam@example.com", KIM);
        when(repository.flush()).thenReturn(Uni.createFrom().voidItem());
        commitFailure = new IllegalStateException("Commit failed");

        assertThrows(IllegalStateException.class,
                () -> service.update(member.getId(), updateRequest("sam@example.com")).await().indefinitely());
        verify(registerService).restoreLogin(member.getKeycloakUserId().toString(), KIM);
        verify(registerService, never()).sendVerifyEmail(anyString());
    }

    @Test
    void updateIsAConflictAndGivesTheLoginBackWhenAnotherMemberMeanwhileGotTheEmail() {
        final var member = stubEmailChange("sam@example.com", KIM);
        when(repository.flush()).thenReturn(Uni.createFrom().failure(
                new ConstraintViolationException("duplicate key", new SQLException("duplicate key", "23505"),
                        MemberConstraints.EMAIL)));

        final var failure = assertThrows(AlreadyExistsException.class,
                () -> service.update(member.getId(), updateRequest("sam@example.com")).await().indefinitely());
        assertEquals("A person with email sam@example.com already exists", failure.getMessage());
        verify(registerService).restoreLogin(member.getKeycloakUserId().toString(), KIM);
    }

    @Test
    void updateFailsWithTheStoreFailureEvenWhenGivingTheLoginBackFails() {
        final var member = stubEmailChange("sam@example.com", KIM);
        when(repository.flush()).thenReturn(Uni.createFrom().failure(new IllegalStateException("Database down")));
        when(registerService.restoreLogin(member.getKeycloakUserId().toString(), KIM))
                .thenReturn(Uni.createFrom().failure(new RegisterException(500, "Keycloak down")));

        assertThrows(IllegalStateException.class,
                () -> service.update(member.getId(), updateRequest("sam@example.com")).await().indefinitely());
    }

    @Test
    void updateWithTheEmailTheMemberHasInAnotherCaseChangesNothing() {
        final var member = TestData.member(club);
        member.setEmail("kim@example.com");
        member.setKeycloakUserId(UUID.randomUUID());
        when(memberAccess.findEditable(member.getId())).thenReturn(Uni.createFrom().item(member));

        assertSame(dto, service.update(member.getId(), updateRequest("Kim@Example.com")).await().indefinitely());
        assertEquals("kim@example.com", member.getEmail());
        verifyNoInteractions(registerService);
    }

    @Test
    void updateRefusesToChangeTheCallersOwnEmail() {
        final var member = stubEmailChange("sam@example.com", KIM);
        when(memberAccess.isOwn(member)).thenReturn(true);

        assertThrows(ForbiddenException.class,
                () -> service.update(member.getId(), updateRequest("sam@example.com")).await().indefinitely());
        assertEquals("kim@example.com", member.getEmail());
        verify(registerService, never()).changeEmail(anyString(), anyString());
        verify(mapper, never()).map(any(UpdateMemberRequest.class), any(MemberEntity.class));
    }

    @Test
    void updateKeepsTheNewEmailWhenTheEmailToVerifyItFails() {
        final var member = stubEmailChange("sam@example.com", KIM);
        when(repository.flush()).thenReturn(Uni.createFrom().voidItem());
        when(registerService.sendVerifyEmail(member.getKeycloakUserId().toString()))
                .thenReturn(Uni.createFrom().failure(new RegisterException(500, "SMTP down")));

        assertSame(dto, service.update(member.getId(), updateRequest("sam@example.com")).await().indefinitely());
        verify(registerService, never()).restoreLogin(anyString(), any());
    }

    @Test
    void updateOfForbiddenMemberChangesNothing() {
        final var id = UUID.randomUUID();
        final var request = UpdateMemberRequest.builder().firstName("Sam").build();
        when(memberAccess.findEditable(id)).thenReturn(Uni.createFrom().failure(new ForbiddenException()));

        assertThrows(ForbiddenException.class, () -> service.update(id, request).await().indefinitely());
        verify(mapper, never()).map(any(UpdateMemberRequest.class), any(MemberEntity.class));
    }

    @Test
    void createWithoutRoleLeavesTheDefaultRolesAlone() {
        final var request = createRequest();
        stubCreate(request);

        assertEquals(Role.MEMBER, request.role());
        service.create(request).await().indefinitely();

        verify(registerService, never()).assignRole(anyString(), any());
    }

    @Test
    void adminCreatesMemberWithRoleAndGetsTheRoleBack() {
        final var request = createRequest(Set.of(club.getId()), Role.INSTRUCTOR);
        final var userId = stubCreate(request);
        when(registerService.assignRole(userId, Role.INSTRUCTOR)).thenReturn(Uni.createFrom().voidItem());
        when(memberAccess.seesRoles()).thenReturn(true);

        final var result = service.create(request).await().indefinitely();

        assertEquals(Optional.of(Role.INSTRUCTOR), result.role());
        verify(registerService).assignRole(userId, Role.INSTRUCTOR);
    }

    @Test
    void createAnswersWithoutTheRoleWhenTheCallerDoesNotSeeRoles() {
        final var request = createRequest();
        stubCreate(request);

        assertEquals(Optional.empty(), service.create(request).await().indefinitely().role());
    }

    @Test
    void createWithForbiddenRoleNeverReachesKeycloak() {
        final var request = createRequest(Set.of(club.getId()), Role.ADMIN);
        when(memberAccess.requireMayGiveRole(Role.ADMIN)).thenReturn(Uni.createFrom().failure(new ForbiddenException()));

        assertThrows(ForbiddenException.class, () -> service.create(request).await().indefinitely());
        verifyNoInteractions(registerService, clubRepository);
    }

    @Test
    void createRemovesKeycloakUserWhenAssigningTheRoleFails() {
        final var request = createRequest(Set.of(club.getId()), Role.ADMIN);
        final var userId = stubCreate(request);
        when(registerService.assignRole(userId, Role.ADMIN)).thenReturn(Uni.createFrom().failure(new RegisterException(500, "Keycloak down")));
        when(registerService.unregister(userId)).thenReturn(Uni.createFrom().voidItem());

        assertThrows(RegisterException.class, () -> service.create(request).await().indefinitely());
        verify(registerService).unregister(userId);
        verify(repository, never()).persistAndFlush(any(MemberEntity.class));
        verify(registerService, never()).sendSetupEmail(anyString());
    }

    @Test
    void adminSeesTheRoleOfAMember() {
        final var entity = TestData.member(club);
        when(memberAccess.findVisible(entity.getId())).thenReturn(Uni.createFrom().item(entity));
        when(memberAccess.seesRoles()).thenReturn(true);
        when(registerService.role(entity.getKeycloakUserId().toString())).thenReturn(Uni.createFrom().item(Optional.of(Role.ADMIN)));

        assertEquals(Optional.of(Role.ADMIN), service.findById(entity.getId()).await().indefinitely().role());
    }

    @Test
    void adminSeesAMemberWithoutKeycloakUserWithoutRole() {
        final var entity = TestData.member(club);
        when(memberAccess.findVisible(entity.getId())).thenReturn(Uni.createFrom().item(entity));
        when(memberAccess.seesRoles()).thenReturn(true);
        when(registerService.role(entity.getKeycloakUserId().toString())).thenReturn(Uni.createFrom().item(Optional.empty()));

        assertEquals(Optional.empty(), service.findById(entity.getId()).await().indefinitely().role());
    }

    @Test
    void plainMemberDoesNotSeeTheRoleOfAMember() {
        final var entity = TestData.member(club);
        when(memberAccess.findVisible(entity.getId())).thenReturn(Uni.createFrom().item(entity));

        assertEquals(Optional.empty(), service.findById(entity.getId()).await().indefinitely().role());
        verify(registerService, never()).role(anyString());
    }

    @Test
    void updateRoleAssignsItInKeycloakAndReturnsIt() {
        final var entity = TestData.member(club);
        when(memberAccess.findForRoleChange(entity.getId())).thenReturn(Uni.createFrom().item(entity));
        when(registerService.assignRole(entity.getId().toString(), Role.INSTRUCTOR)).thenReturn(Uni.createFrom().voidItem());

        final var result = service.updateRole(entity.getId(), Role.INSTRUCTOR).await().indefinitely();

        assertEquals(Optional.of(Role.INSTRUCTOR), result.role());
        verify(registerService).assignRole(entity.getId().toString(), Role.INSTRUCTOR);
    }

    @Test
    void forbiddenRoleChangeNeverReachesKeycloak() {
        final var id = UUID.randomUUID();
        when(memberAccess.findForRoleChange(id)).thenReturn(Uni.createFrom().failure(new ForbiddenException()));

        assertThrows(ForbiddenException.class, () -> service.updateRole(id, Role.ADMIN).await().indefinitely());
        verifyNoInteractions(registerService);
    }

    @Test
    void roleChangeOfAMemberWithoutALoginIsRefusedAndNeverReachesKeycloak() {
        final var entity = TestData.member(club);
        entity.setKeycloakUserId(null);
        when(memberAccess.findForRoleChange(entity.getId())).thenReturn(Uni.createFrom().item(entity));

        assertThrows(NoRoleWithoutLoginException.class, () -> service.updateRole(entity.getId(), Role.INSTRUCTOR).await().indefinitely());
        verifyNoInteractions(registerService);
    }

    @Test
    void createWithoutEmailStoresAMemberWithoutALoginAndNeverReachesKeycloak() {
        final var entity = new MemberEntity();
        final var request = createRequest(Set.of(club.getId()), null, null);
        when(memberAccess.requireEditableClubs(Set.of(club.getId()))).thenReturn(Uni.createFrom().voidItem());
        when(clubRepository.findByIds(Set.of(club.getId()))).thenReturn(Uni.createFrom().item(Set.of(club)));
        when(mapper.map(request)).thenReturn(entity);
        when(repository.persistAndFlush(any(MemberEntity.class))).thenAnswer(invocation -> Uni.createFrom().item(invocation.<MemberEntity>getArgument(0)));

        final var result = service.create(request).await().indefinitely();

        assertSame(dto, result);
        assertNotNull(entity.getId());
        assertNull(entity.getKeycloakUserId());
        assertEquals(Set.of(club), entity.getClubs());
        verifyNoInteractions(registerService);
    }

    @Test
    void createWithoutEmailWithARoleAboveMemberIsRefusedAndStoresNothing() {
        final var request = createRequest(Set.of(club.getId()), Role.INSTRUCTOR, null);

        assertThrows(BadRequestException.class, () -> service.create(request).await().indefinitely());
        verifyNoInteractions(registerService, repository);
    }

    @Test
    void sendSetupEmailSendsItAgainToTheKeycloakUserOfAnEditableMember() {
        final var entity = TestData.member(club);
        when(memberAccess.findEditable(entity.getId())).thenReturn(Uni.createFrom().item(entity));
        when(registerService.sendSetupEmail(entity.getKeycloakUserId().toString())).thenReturn(Uni.createFrom().voidItem());

        service.sendSetupEmail(entity.getId()).await().indefinitely();

        verify(registerService).sendSetupEmail(entity.getKeycloakUserId().toString());
    }

    @Test
    void sendSetupEmailToAMemberWithoutALoginIsRefusedAndNeverReachesKeycloak() {
        final var entity = TestData.member(club);
        entity.setKeycloakUserId(null);
        when(memberAccess.findEditable(entity.getId())).thenReturn(Uni.createFrom().item(entity));

        assertThrows(NoLoginException.class, () -> service.sendSetupEmail(entity.getId()).await().indefinitely());
        verifyNoInteractions(registerService);
    }

    @Test
    void sendSetupEmailFailsWhenTheKeycloakUserNoLongerExists() {
        final var entity = TestData.member(club);
        when(memberAccess.findEditable(entity.getId())).thenReturn(Uni.createFrom().item(entity));
        when(registerService.sendSetupEmail(entity.getKeycloakUserId().toString()))
                .thenReturn(Uni.createFrom().failure(new RegisterException(404, "HTTP 404 Not Found")));

        final var failure = assertThrows(RegisterException.class, () -> service.sendSetupEmail(entity.getId()).await().indefinitely());
        assertEquals(404, failure.keycloakStatus());
    }

    @Test
    void sendSetupEmailToAForbiddenMemberNeverReachesKeycloak() {
        final var id = UUID.randomUUID();
        when(memberAccess.findEditable(id)).thenReturn(Uni.createFrom().failure(new ForbiddenException()));

        assertThrows(ForbiddenException.class, () -> service.sendSetupEmail(id).await().indefinitely());
        verifyNoInteractions(registerService);
    }
}
