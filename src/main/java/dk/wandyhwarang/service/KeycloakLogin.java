package dk.wandyhwarang.service;

/**
 * How a Keycloak user logs in: their username, their email and whether the email is verified. Kept from before an
 * email change, so the change can be undone.
 */
public record KeycloakLogin(String username, String email, boolean emailVerified) {
}
