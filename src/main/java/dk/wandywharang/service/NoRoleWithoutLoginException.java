package dk.wandywharang.service;

import java.util.UUID;

/**
 * The Member has no login, so they have no Role to change (ADR 0004). They get one when they get a login.
 */
public class NoRoleWithoutLoginException extends RuntimeException {

    public NoRoleWithoutLoginException(UUID memberId) {
        super(String.format("Member with id = %s has no login, so no Role", memberId));
    }
}
