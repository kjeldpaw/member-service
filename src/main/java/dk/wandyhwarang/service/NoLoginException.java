package dk.wandyhwarang.service;

import java.util.UUID;

/**
 * The Member has no login, so there is no Keycloak user to send a Setup Email to or whose email to change. They get one
 * when they get a login.
 */
public class NoLoginException extends RuntimeException {

    public NoLoginException(UUID memberId) {
        super(String.format("Member with id = %s has no login", memberId));
    }
}
