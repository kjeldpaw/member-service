package dk.wandywharang.service;

import dk.wandywharang.api.Member;
import dk.wandywharang.entity.MemberEntity;
import dk.wandywharang.repository.MemberRepository;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.RequestScoped;
import lombok.RequiredArgsConstructor;
import lombok.extern.jbosslog.JBossLog;

import java.util.UUID;
import java.util.function.Function;

/**
 * Gives a Member without a login their own login, whoever may do so (ADR 0004). The Member keeps their id, so their
 * Clubs, Graduations, References and Guardians stay theirs.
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
     * and the setup email is sent only once the link is safely stored. To know that, the link is stored, and the
     * Member mapped, in a transaction of its own: a failure to map, such as reading the Role, or to commit, rolls the
     * link back and removes the Keycloak user. Call this within a session but not a transaction.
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
                        .call(() -> registerService.sendSetupEmail(userId)
                                .onFailure().invoke(e -> log.warnf(e, "Could not send setup email to Keycloak user %s", userId))
                                .onFailure().recoverWithNull()));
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
