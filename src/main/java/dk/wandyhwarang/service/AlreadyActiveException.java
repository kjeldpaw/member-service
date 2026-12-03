package dk.wandyhwarang.service;

import java.util.UUID;

/**
 * The Member is already Active, so they can't be made Active again (ADR 0007).
 */
public class AlreadyActiveException extends RuntimeException {

    public AlreadyActiveException(UUID memberId) {
        super(String.format("Member with id = %s is already Active", memberId));
    }
}
