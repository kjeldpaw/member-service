package dk.wandyhwarang.service;

import java.util.UUID;

/**
 * The Member is already Former, so they can't be marked Former again (ADR 0007).
 */
public class AlreadyFormerException extends RuntimeException {

    public AlreadyFormerException(UUID memberId) {
        super(String.format("Member with id = %s is already Former", memberId));
    }
}
