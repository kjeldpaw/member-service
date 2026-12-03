package dk.wandyhwarang.service;

import dk.wandyhwarang.api.Member;
import dk.wandyhwarang.entity.MemberEntity;
import dk.wandyhwarang.repository.MemberRepository;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.unchecked.Unchecked;
import jakarta.enterprise.context.RequestScoped;
import lombok.RequiredArgsConstructor;
import lombok.extern.jbosslog.JBossLog;

import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Gives a Member without a login their own login, whoever may do so (ADR 0004), and changes the email of a Member's
 * login. The Member keeps their id, so their Clubs, Graduations, References and Guardians stay theirs.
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
     * another Member has the email.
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
        // Concurrent requests can all pass this check; the database constraints are the backstop, see link.
        return repository.findByEmail(email)
                .onItem().ifNotNull().failWith(() -> new AlreadyExistsException(email))
                .chain(() -> registerService.register(email, member.getFirstName(), member.getLastName()))
                .chain(userId -> transactions.run(() -> link(member, email, UUID.fromString(userId))
                                .chain(repository::fetchDetails)
                                .chain(map::apply))
                        .onFailure().call(() -> registerService.unregister(userId)
                                .onFailure().invoke(e -> log.warnf(e, "Could not remove Keycloak user %s", userId))
                                .onFailure().recoverWithNull())
                        .chain(linked -> sendSetupEmail(userId).map(linked::withSetupEmailSent)));
    }

    /**
     * Changes the Member's email to the new one, in their Keycloak user too, and runs the rest of the update in the
     * same transaction. With no new email, or the one they have, it only runs the update. A Member without a login
     * has no email to change: they are given a login instead, so a new email for them is a conflict, as is one that
     * another Member or Keycloak user has.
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
        if (email == null || email.equals(member.getEmail())) {
            return transactions.run(update);
        }
        if (!member.hasLogin()) {
            return Uni.createFrom().failure(new NoLoginException(member.getId()));
        }
        final var userId = member.getKeycloakUserId().toString();
        // Concurrent requests can all pass this check; the database constraints are the backstop, see storeEmail.
        return repository.findByEmail(email)
                .onItem().ifNotNull().invoke(Unchecked.consumer(other -> {
                    if (!other.getId().equals(member.getId())) {
                        throw new AlreadyExistsException(email);
                    }
                }))
                .chain(() -> registerService.changeEmail(userId, email))
                .chain(before -> transactions.run(() -> storeEmail(member, email).chain(ignored -> update.get()))
                        .onFailure().call(() -> registerService.restoreLogin(userId, before)
                                .onFailure().invoke(e -> log.errorf(e,
                                        "Could not give Keycloak user %s back their email %s", userId, before.email()))
                                .onFailure().recoverWithNull()))
                .call(ignored -> registerService.sendVerifyEmail(userId)
                        .onFailure().invoke(e -> log.warnf(e, "Could not send verify email to Keycloak user %s", userId))
                        .onFailure().recoverWithNull());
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
     * Flushes the email, so a Member who meanwhile got the same one fails here, inside the chain, as an
     * {@link AlreadyExistsException}, and not at commit.
     */
    private Uni<Void> storeEmail(MemberEntity member, String email) {
        member.setEmail(email);
        return repository.flush()
                .onFailure().transform(failure -> MemberConstraints.translateViolationOrPassThrough(failure, member));
    }

    /**
     * Flushes the link, so a Member who meanwhile got the same email or login fails here, inside the chain, as an
     * {@link AlreadyExistsException}, and not at commit.
     */
    private Uni<MemberEntity> link(MemberEntity member, String email, UUID keycloakUserId) {
        member.setEmail(email);
        member.setKeycloakUserId(keycloakUserId);
        return repository.flush()
                .onFailure().transform(failure -> MemberConstraints.translateViolationOrPassThrough(failure, member))
                .replaceWith(member);
    }
}
