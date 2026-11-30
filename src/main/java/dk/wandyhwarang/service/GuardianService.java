package dk.wandyhwarang.service;

import dk.wandyhwarang.api.Member;
import dk.wandyhwarang.api.UpdateProfileRequest;
import io.smallrye.mutiny.Uni;

import java.util.UUID;

/**
 * Guardians: Members who look after other Members' Profiles.
 */
public interface GuardianService {

    /**
     * Makes the Member with the email a Guardian of the Member with the id, unless they already are. Only an Instructor
     * of the Member's Clubs or an Admin may do this, and the Guardian may belong to any Club. Not found if the
     * current user may not see the Member or no Member has the email. A Member can't be their own Guardian.
     */
    Uni<Member> link(UUID id, String email);

    /**
     * Ends the guardianship of the Guardian with the id over the Member, if there is one. The same people who may link
     * a Guardian may end one.
     */
    Uni<Member> end(UUID id, UUID guardianId);

    /**
     * The Profile of a Member the logged-in person looks after. Not found for anyone but their Guardians.
     */
    Uni<Member> findLookedAfter(UUID id);

    /**
     * Updates the Profile of a Member the logged-in person looks after, as they update their own: never the email or
     * the Clubs. Not found for anyone but their Guardians.
     */
    Uni<Member> updateLookedAfter(UUID id, UpdateProfileRequest request);

    /**
     * Gives a Member the logged-in person looks after their own login with the email, as an Instructor or Admin can.
     * They stay the Member's Guardian. Not found for anyone but the Member's Guardians.
     */
    Uni<Member> giveLogin(UUID id, String email);
}
