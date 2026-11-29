package dk.wandywharang.service;

import dk.wandywharang.entity.MemberEntity;
import dk.wandywharang.repository.MemberRepository;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.RequestScoped;
import lombok.RequiredArgsConstructor;
import lombok.extern.jbosslog.JBossLog;

import java.util.UUID;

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

    /**
     * Creates the Keycloak user with the email and the Member's name, and links the Member to it. The new user gets
     * the lowest Role through the realm's default roles. As on create, if storing the link fails the Keycloak user is
     * removed again on a best-effort basis, and the setup email is sent only once the link is stored. Fails with a
     * conflict if the Member already has a login or another Member has the email.
     */
    public Uni<MemberEntity> give(MemberEntity member, String email) {
        if (member.getKeycloakUserId() != null) {
            return Uni.createFrom().failure(new HasLoginException(member.getId()));
        }
        // Concurrent requests can all pass this check; the database constraints are the backstop, see link.
        return repository.findByEmail(email)
                .onItem().ifNotNull().failWith(() -> new AlreadyExistsException(email))
                .chain(() -> registerService.register(email, member.getFirstName(), member.getLastName()))
                .chain(userId -> link(member, email, UUID.fromString(userId))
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
