package dk.wandyhwarang.service;

import dk.wandyhwarang.api.CreateMemberRequest;
import dk.wandyhwarang.api.Role;
import io.smallrye.mutiny.Uni;

import java.util.Optional;

public interface RegisterService {

    /**
     * Creates the member as a Keycloak user. The realm's default roles grant the {@code member} role.
     *
     * @return the Keycloak user id, to link the Member's login to (ADR 0004)
     */
    default Uni<String> register(CreateMemberRequest request) {
        return register(request.email(), request.firstName(), request.lastName());
    }

    /**
     * Creates a Keycloak user who logs in with the email. The realm's default roles grant the {@code member} role.
     *
     * @return the Keycloak user id
     */
    Uni<String> register(String email, String firstName, String lastName);

    /**
     * The user's Role, from their effective realm roles, or empty if Keycloak doesn't know the user.
     */
    Uni<Optional<Role>> role(String userId);

    /**
     * Gives the user the realm roles of the Role and takes away the {@code instructor} and {@code admin} roles that
     * it doesn't include. The {@code member} role is never taken away.
     */
    Uni<Void> assignRole(String userId, Role role);

    /**
     * Asks Keycloak to email the user a link for setting a password and verifying the email address.
     */
    Uni<Void> sendSetupEmail(String userId);

    /**
     * Removes the Keycloak user. A user Keycloak does not know counts as removed; any other failure fails the
     * returned Uni.
     */
    Uni<Void> unregister(String userId);
}
