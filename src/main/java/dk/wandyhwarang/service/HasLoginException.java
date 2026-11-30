package dk.wandyhwarang.service;

import java.util.UUID;

/**
 * The Member already has a login, so they can't be given one (ADR 0004).
 */
public class HasLoginException extends RuntimeException {

    public HasLoginException(UUID memberId) {
        super(String.format("Member with id = %s already has a login", memberId));
    }
}
