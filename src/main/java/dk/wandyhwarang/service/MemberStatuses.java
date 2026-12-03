package dk.wandyhwarang.service;

import dk.wandyhwarang.api.MemberStatus;
import dk.wandyhwarang.entity.MemberEntity;

import java.util.UUID;
import java.util.function.Function;

/**
 * Refuses what a Member's status doesn't allow (ADR 0007), such as giving a Former Member a login, or making an Active
 * Member Active again.
 */
final class MemberStatuses {

    private MemberStatuses() {
    }

    /**
     * Fails with the refusal, made from the Member's id, unless the Member has the status.
     *
     * @return the Member
     */
    static MemberEntity require(MemberEntity member, MemberStatus status,
                                Function<UUID, ? extends RuntimeException> refusal) {
        if (member.getStatus() != status) {
            throw refusal.apply(member.getId());
        }
        return member;
    }
}
