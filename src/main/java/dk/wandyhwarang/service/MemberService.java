package dk.wandyhwarang.service;

import dk.wandyhwarang.api.CreateMemberRequest;
import dk.wandyhwarang.api.CreateProfileRequest;
import dk.wandyhwarang.api.Member;
import dk.wandyhwarang.api.Role;
import dk.wandyhwarang.api.UpdateMemberRequest;
import dk.wandyhwarang.api.UpdateProfileRequest;
import io.smallrye.mutiny.Uni;

import java.util.List;
import java.util.UUID;

public interface MemberService {

    Uni<List<Member>> findAll();

    /**
     * The Member, with their Role if the current user is an Admin or Instructor.
     */
    Uni<Member> findById(UUID id);

    /**
     * The logged-in person's own Member record, their Profile, with the Members they look after as Guardian.
     */
    Uni<Member> findProfile();

    /**
     * Updates the logged-in person's Profile. Every role may do this, but it never changes the email or the Clubs.
     */
    Uni<Member> updateProfile(UpdateProfileRequest request);

    /**
     * Creates the Member record of the logged-in person, with the Keycloak user id and email from their token, in any
     * Clubs. Fails with {@link AlreadyExistsException} if they already have a Member record or another Member has the
     * email.
     */
    Uni<Member> createProfile(CreateProfileRequest request);

    /**
     * Creates the Member and their Keycloak user, with the requested Role. Only Admins may ask for a Role above
     * {@link Role#MEMBER}. Admins and Instructors get the Role back.
     */
    Uni<Member> create(CreateMemberRequest request);

    /**
     * Updates the Member, and changes their email, also in Keycloak, if the request has a new one. The new email must
     * be verified again, and an email to verify it is sent. A conflict if the Member has no login, or another Member
     * or Keycloak user has the email.
     */
    Uni<Member> update(UUID id, UpdateMemberRequest request);

    /**
     * Changes the Member's Role in Keycloak. Only Admins may do this, and not for themselves. The new Role applies
     * from the Member's next token.
     */
    Uni<Member> updateRole(UUID id, Role role);

    /**
     * Adds the Member to the Club, unless they already belong to it.
     */
    Uni<Member> addClub(UUID id, UUID clubId);

    /**
     * Removes the Member from the Club, unless they don't belong to it.
     */
    Uni<Member> removeClub(UUID id, UUID clubId);

    /**
     * Deletes the Member and then the Keycloak user they are linked to, if any. A Keycloak user that is already gone
     * is not an error.
     */
    Uni<Void> delete(UUID id);

    /**
     * Marks an Active Member as Former: ends every Guardian link they are on, on either side, removes their login link
     * and then deletes their Keycloak user, which takes their Role with it. Their email is kept as a contact address.
     * Fails with {@link AlreadyFormerException} if the Member is already Former.
     */
    Uni<Member> markFormer(UUID id);

    /**
     * Gives a Member without a login their own login with the email, which makes them a Plain Member. Open to those who
     * may edit the Member. A conflict if the Member already has a login or another Member has the email.
     */
    Uni<Member> giveLogin(UUID id, String email);

    /**
     * Makes a Former Member Active again, keeping their id, Clubs and history. With an email they are given a login
     * with it, as by {@link #giveLogin}; without one they are Active without a login, and their email is cleared. Open
     * to those who may edit the Member. A conflict if the Member is already Active, or another Member or Keycloak user
     * has the email; then nothing changes.
     */
    Uni<Member> makeActive(UUID id, String email);

    /**
     * Sends the Member's Setup Email again, which after setup works as a password reset. Open to those who may edit the
     * Member. A conflict if the Member has no login. A Keycloak failure, such as a linked Keycloak user that no longer
     * exists, fails with {@link RegisterException}.
     */
    Uni<Void> sendSetupEmail(UUID id);
}
