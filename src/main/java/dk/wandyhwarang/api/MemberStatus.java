package dk.wandyhwarang.api;

/**
 * Whether a Member trains in Wandy Hwa Rang today (ADR 0007). A Former Member has no login and so no Role, and is
 * never Eligible.
 */
public enum MemberStatus {
    ACTIVE, FORMER
}
