package dk.wandyhwarang.service;

import java.util.UUID;

/**
 * The Member is a Former Member, so they can't have a login, a Role or a Guardian link (ADR 0007). They can get a login
 * when they are made Active again.
 */
public class FormerMemberException extends RuntimeException {

    public FormerMemberException(UUID memberId, String refused) {
        super(String.format("Member with id = %s is a Former Member, so %s", memberId, refused));
    }
}
