package dk.wandyhwarang.service;

import dk.wandyhwarang.api.Member;
import dk.wandyhwarang.api.MemberStatus;
import dk.wandyhwarang.entity.MemberEntity;
import dk.wandyhwarang.repository.MemberRepository;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.RequestScoped;
import lombok.RequiredArgsConstructor;
import lombok.extern.jbosslog.JBossLog;

import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Gives a Member without a login their own login, whoever may do so (ADR 0004), changes the email of a Member's login,
 * and takes the login away from a Member made Former or gives one to a Member made Active again (ADR 0007). The Member
 * keeps their id, so their Clubs, Graduations, References and Guardians stay theirs.
 */
@JBossLog
@RequestScoped
@RequiredArgsConstructor
public class MemberLogins {
    private final MemberRepository repository;
    private final RegisterService registerService;
    private final Transactions transactions;

    /**
     * Creates the Keycloak user with the email and the Member's name, and links the Member to it. The new user gets
     * the lowest Role through the realm's default roles. Fails with a conflict if the Member already has a login or
     * another Member has the email, and so does a Former Member, who is made Active first.
     * <p>
     * As on create, the Keycloak user is removed again on a best-effort basis if anything after creating it fails,
     * and the Setup Email is sent only once the link is safely stored. The Member answered says whether it was sent.
     * To know that the link is stored, it is stored, and the Member mapped, in a transaction of its own: a failure to
     * map, such as reading the Role, or to commit, rolls the link back and removes the Keycloak user. Call this within
     * a session but not a transaction.
     *
     * @param map maps the linked Member for the response, inside the transaction
     */
    public Uni<Member> give(MemberEntity member, String email, Function<MemberEntity, Uni<Member>> map) {
        if (member.hasLogin()) {
            return Uni.createFrom().failure(new HasLoginException(member.getId()));
        }
        return Uni.createFrom().item(member)
                .invoke(it -> MemberStatuses.require(it, MemberStatus.ACTIVE,
                        id -> new FormerMemberException(id, "be given a login")))
                .chain(it -> login(it, email, map));
    }

    /**
     * Makes a Former Member Active again (ADR 0007). With an email, they are given a login with it as by {@link #give},
     * and become Active in the same transaction as the link is stored, so a failure leaves them Former. The email may be
     * the one they already have as a contact address, but not one another Member or Keycloak user has. Without an
     * email, they become Active without a login and their email is cleared. Call this within a session but not a
     * transaction.
     *
     * @param map maps the Active Member for the response, inside the transaction
     */
    public Uni<Member> makeActive(MemberEntity member, String email, Function<MemberEntity, Uni<Member>> map) {
        if (email != null) {
            return login(member, email, map);
        }
        return transactions.run(() -> {
            member.setStatus(MemberStatus.ACTIVE);
            member.setEmail(null);
            return flush(member).chain(repository::fetchDetails).chain(map::apply);
        });
    }

    /**
     * Marks the Member Former and takes away their login, if they have one (ADR 0007). The database changes are flushed
     * before the Keycloak user is deleted, so a change the database refuses never deletes the login. If Keycloak fails
     * to delete it, this fails, so the caller's transaction rolls back and the Member is never Former while their login
     * survives. Call this within a transaction.
     */
    public Uni<MemberEntity> makeFormer(MemberEntity member) {
        final var login = member.getKeycloakUserId();
        member.setStatus(MemberStatus.FORMER);
        member.setKeycloakUserId(null);
        return flush(member)
                .call(() -> login == null
                        ? Uni.createFrom().voidItem()
                        : registerService.unregister(login.toString()));
    }

    /**
     * Creates the Keycloak user and links the Member to it, see {@link #give}. The link makes a Former Member Active.
     */
    private Uni<Member> login(MemberEntity member, String email, Function<MemberEntity, Uni<Member>> map) {
        // Concurrent requests can all pass this check; the database constraints are the backstop, see link.
        return requireUnused(member, email)
                .chain(() -> registerService.register(email, member.getFirstName(), member.getLastName()))
                .chain(userId -> transactions.run(() -> link(member, email, UUID.fromString(userId))
                                .chain(repository::fetchDetails)
                                .chain(map::apply))
                        .onFailure().call(() -> bestEffort(registerService.unregister(userId),
                                "Could not remove Keycloak user %s", userId))
                        .chain(linked -> sendSetupEmail(userId).map(linked::withSetupEmailSent)));
    }

    /**
     * Changes the Member's email to the new one, in their Keycloak user too, and runs the rest of the update in the
     * same transaction. With no new email, or the one they have in any case, it only runs the update. An Active Member
     * without a login has no email to change: they are given a login instead, so a new email for them is a conflict,
     * as is one that another Member or Keycloak user has. A Former Member's email is only a contact address, see
     * {@link #changeContactEmail}.
     * <p>
     * Keycloak is changed first, so if it refuses, the database is never changed. The email and the update are stored
     * in a transaction of their own; if that fails, including its commit, the Keycloak user gets their login back on
     * a best-effort basis, so the store failure is what the caller sees. Only once they are stored is the email to
     * verify the new address sent, and a failure to send it is logged but doesn't fail the change. Call this within a
     * session but not a transaction.
     *
     * @param update applies the rest of the update to the Member and maps them for the response, inside the
     *               transaction
     */
    public Uni<Member> changeEmail(MemberEntity member, String email, Supplier<Uni<Member>> update) {
        if (member.isFormer()) {
            return changeContactEmail(member, email, update);
        }
        if (!changesEmail(member, email)) {
            return transactions.run(update);
        }
        if (!member.hasLogin()) {
            return Uni.createFrom().failure(new NoLoginException(member.getId()));
        }
        final var userId = member.getKeycloakUserId().toString();
        // Concurrent requests can all pass this check; the database constraints are the backstop, see flush.
        return requireUnused(member, email)
                .chain(() -> registerService.changeEmail(userId, email))
                .chain(before -> transactions.run(() -> {
                            member.setEmail(email);
                            return flush(member).chain(ignored -> update.get());
                        })
                        .onFailure().call(() -> bestEffort(registerService.restoreLogin(userId, before),
                                "Could not give Keycloak user %s back their email %s", userId, before.email())))
                .call(ignored -> bestEffort(registerService.sendVerifyEmail(userId),
                        "Could not send the email to verify the new address to Keycloak user %s", userId));
    }

    /**
     * A Former Member has no login, so their email is only a contact address (ADR 0007): it is set as it is, with no
     * Keycloak user and nothing to verify. No email leaves it as it is, and a blank one clears it. One that another
     * Member has is a conflict.
     */
    private Uni<Member> changeContactEmail(MemberEntity member, String email, Supplier<Uni<Member>> update) {
        if (email == null) {
            return transactions.run(update);
        }
        final var contact = email.isBlank() ? null : email;
        final var unused = contact == null ? Uni.createFrom().voidItem() : requireUnused(member, contact);
        // Concurrent requests can all pass this check; the database constraints are the backstop, see flush.
        return unused.chain(() -> transactions.run(() -> {
            member.setEmail(contact);
            return flush(member).chain(ignored -> update.get());
        }));
    }

    /**
     * Whether the email would change the Member's: a new one, ignoring case as Keycloak and the database do. No email
     * changes nothing.
     */
    static boolean changesEmail(MemberEntity member, String email) {
        return email != null && !email.equalsIgnoreCase(member.getEmail());
    }

    /**
     * Sends the Setup Email to the Keycloak user. A failure doesn't fail the caller: it is logged, and the answer is
     * {@code false}, so the response can say the email wasn't sent.
     */
    Uni<Boolean> sendSetupEmail(String userId) {
        return registerService.sendSetupEmail(userId)
                .replaceWith(true)
                .onFailure().invoke(e -> log.warnf(e, "Could not send Setup Email to Keycloak user %s", userId))
                .onFailure().recoverWithItem(false);
    }

    /**
     * Fails with {@link AlreadyExistsException} if a Member other than this one has the email. The Member's own row
     * doesn't count, so a Former Member's contact email can become their login.
     */
    private Uni<Void> requireUnused(MemberEntity member, String email) {
        return repository.findByEmail(email)
                .onItem().ifNotNull().transform(other -> other.getId().equals(member.getId()) ? null : other)
                .onItem().ifNotNull().failWith(() -> new AlreadyExistsException(email))
                .replaceWithVoid();
    }

    /**
     * Stores the link, so the Member can be given a login. A Member with a login is Active.
     */
    private Uni<MemberEntity> link(MemberEntity member, String email, UUID keycloakUserId) {
        member.setStatus(MemberStatus.ACTIVE);
        member.setEmail(email);
        member.setKeycloakUserId(keycloakUserId);
        return flush(member);
    }

    /**
     * Flushes the Member, so one who meanwhile got the same email or login fails here, inside the chain, as an
     * {@link AlreadyExistsException}, and not at commit.
     */
    private Uni<MemberEntity> flush(MemberEntity member) {
        return repository.flush()
                .onFailure().transform(failure -> MemberConstraints.translateViolationOrPassThrough(failure, member))
                .replaceWith(member);
    }

    /**
     * Runs work whose failure must not fail the caller, such as undoing a change in Keycloak after the database failed:
     * a failure is logged, with the message, and swallowed, so the caller's own outcome stands.
     */
    private static Uni<Void> bestEffort(Uni<Void> work, String format, Object... params) {
        return work
                .onFailure().invoke(e -> log.warnf(e, format, params))
                .onFailure().recoverWithNull();
    }
}
