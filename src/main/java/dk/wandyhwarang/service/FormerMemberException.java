package dk.wandyhwarang.service;

import java.util.UUID;

/**
 * The Member is a Former Member, so they can't have a login, a Role or a Guardian link (ADR 0007). They can get a login
 * when they are made Active again.
 */
public class FormerMemberException extends RuntimeException {

    /**
     * @param refused what a Former Member can't do, such as "be given a login"
     */
    public FormerMemberException(UUID memberId, String refused) {
        super(String.format("Member with id = %s is a Former Member and can't %s", memberId, refused));
    }
}
