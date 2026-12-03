package dk.wandyhwarang.it;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Set;
import java.util.UUID;

import static dk.wandyhwarang.it.MemberRequests.newEmail;
import static dk.wandyhwarang.it.MemberRequests.updateBody;
import static dk.wandyhwarang.it.TestRealm.CLUB_A;
import static dk.wandyhwarang.it.TestRealm.CLUB_C;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Admins and Instructors change a Member's email, over HTTP against real Postgres, Keycloak and Mailpit. The email is
 * the Member's login, so it changes in both.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class ChangeEmailIT {
    private static final String MEMBERS = "/api/v1/members";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void anAdminChangesItInTheDatabaseAndInKeycloakWhichAsksForItToBeVerifiedAgain() throws SQLException {
        final var person = memberWithLogin(CLUB_A);
        final var email = newEmail();

        update(TestRealm.ADMIN.token(), person.memberId(), email)
                .statusCode(200)
                .body("email", equalTo(email));

        get(person.memberId()).body("email", equalTo(email));
        final var user = KeycloakTestSupport.user(person.person().id());
        assertEquals(email, user.getEmail());
        assertFalse(user.isEmailVerified());
        // The test realm, like production's, doesn't allow editing usernames, so it stays the old email
        assertEquals(person.person().username(), user.getUsername());
        assertEquals(email, Mailpit.setupEmailTo(email).to());
        // Login is by email, so the Member logs in with the new one and their old password
        KeycloakTestSupport.tokenFor(email, person.person().password());
    }

    @Test
    void anEmailThatAKeycloakUserWithoutAMemberRecordHasIsAConflictThatChangesNothing() throws SQLException {
        final var person = memberWithLogin(CLUB_A);
        final var taken = TestRealm.newPerson("member").username();

        update(TestRealm.ADMIN.token(), person.memberId(), taken).statusCode(409);

        assertNothingChanged(person, taken);
    }

    @Test
    void anotherMembersEmailIsAConflictThatChangesNothing() throws SQLException {
        final var person = memberWithLogin(CLUB_A);
        final var other = memberWithLogin(CLUB_C).person().username();

        update(TestRealm.ADMIN.token(), person.memberId(), other.toUpperCase()).statusCode(409);

        assertNothingChanged(person, other);
    }

    @Test
    void anInstructorChangesItForAMemberOfTheirClub() throws SQLException {
        final var person = memberWithLogin(CLUB_A);
        final var email = newEmail();

        update(TestRealm.INSTRUCTOR_AB.token(), person.memberId(), email)
                .statusCode(200)
                .body("email", equalTo(email));

        assertEquals(email, KeycloakTestSupport.user(person.person().id()).getEmail());
    }

    @Test
    void anInstructorOutsideTheMembersClubsIsRefusedAndNothingChanges() throws SQLException {
        final var person = memberWithLogin(CLUB_A);
        final var email = newEmail();

        update(TestRealm.INSTRUCTOR_C.token(), person.memberId(), email).statusCode(403);

        assertNothingChanged(person, email);
    }

    @Test
    void anInstructorMayNotChangeTheirOwnEmailButMayEditTheRestOfTheirRecord() {
        final var instructor = TestRealm.INSTRUCTOR_AB;
        final var email = newEmail();

        update(instructor.token(), instructor.id(), email).statusCode(403);

        assertEquals(instructor.username(), KeycloakTestSupport.user(instructor.id()).getEmail());
        get(instructor.id()).body("email", equalTo(instructor.username()));
        update(instructor.token(), instructor.id(), instructor.username()).statusCode(200);
    }

    @Test
    void theEmailTheMemberAlreadyHasChangesNothingInKeycloak() throws SQLException {
        final var person = memberWithLogin(CLUB_A);

        update(TestRealm.ADMIN.token(), person.memberId(), person.person().username()).statusCode(200);

        assertNothingChanged(person, person.person().username());
    }

    @Test
    void theEmailTheMemberHasInAnotherCaseChangesNothingInKeycloak() throws SQLException {
        final var person = memberWithLogin(CLUB_A);

        update(TestRealm.ADMIN.token(), person.memberId(), person.person().username().toUpperCase()).statusCode(200);

        assertNothingChanged(person, person.person().username());
    }

    @Test
    void aMemberWithoutALoginIsAConflictAndKeepsNoEmail() {
        final var id = UUID.fromString(MemberRequests.createWithoutLogin(CLUB_A));

        update(TestRealm.ADMIN.token(), id, newEmail()).statusCode(409);

        get(id).body("email", nullValue());
    }

    /**
     * The Member and their Keycloak user still have their old, verified email, and nothing was sent to the email they
     * were given.
     */
    private void assertNothingChanged(PersonWithMember person, String given) {
        get(person.memberId()).body("email", equalTo(person.person().username()));
        final var user = KeycloakTestSupport.user(person.person().id());
        assertEquals(person.person().username(), user.getEmail());
        assertTrue(user.isEmailVerified());
        assertEquals(0, Mailpit.emailCountTo(given));
    }

    /**
     * A new person with a Member record in the Club. Their Keycloak user is made directly, with a password and a
     * verified email.
     */
    private PersonWithMember memberWithLogin(UUID club) throws SQLException {
        final var person = TestRealm.newPerson("member");
        final var memberId = TestDatabase.insertMemberWithLogin(dataSource, person.id(), person.username(), Set.of(club));
        return new PersonWithMember(person, memberId);
    }

    private record PersonWithMember(TestRealm.Person person, UUID memberId) {
    }

    private static ValidatableResponse update(String token, UUID id, String email) {
        return given()
                .auth().oauth2(token)
                .contentType("application/json").body(updateBody("Kim", email))
                .put(MEMBERS + "/{id}", id)
                .then();
    }

    private static ValidatableResponse get(UUID id) {
        return given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(200);
    }
}
