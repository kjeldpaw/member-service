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
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dk.wandyhwarang.it.TestRealm.CLUB_A;
import static dk.wandyhwarang.it.TestRealm.CLUB_C;
import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Admins and Instructors send a Member's Setup Email again, over HTTP against real Postgres, Keycloak and Mailpit.
 * Access follows the rule for who may edit the Member.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class ResendSetupEmailIT {
    private static final String MEMBERS = "/api/v1/members";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void anAdminSendsItToAMemberInAnyClub() throws SQLException {
        final var person = memberWithLogin("member", CLUB_C);

        sendSetupEmail(TestRealm.ADMIN.token(), person.memberId()).statusCode(204);

        assertEquals(person.email(), Mailpit.setupEmailTo(person.email()).assertLinksBackToTheApp().to());
    }

    @Test
    void anInstructorSendsItToAMemberOfTheirClub() throws SQLException {
        final var person = memberWithLogin("member", CLUB_A);

        sendSetupEmail(TestRealm.INSTRUCTOR_AB.token(), person.memberId()).statusCode(204);

        assertEquals(person.email(), Mailpit.setupEmailTo(person.email()).assertLinksBackToTheApp().to());
    }

    @Test
    void anInstructorSendsItToAnAdminInTheirClub() throws SQLException {
        final var admin = memberWithLogin("admin", CLUB_A);

        sendSetupEmail(TestRealm.INSTRUCTOR_AB.token(), admin.memberId()).statusCode(204);

        assertEquals(admin.email(), Mailpit.setupEmailTo(admin.email()).assertLinksBackToTheApp().to());
    }

    @Test
    void anInstructorOutsideTheMembersClubsIsRefused() throws SQLException {
        final var person = memberWithLogin("member", CLUB_A);

        sendSetupEmail(TestRealm.INSTRUCTOR_C.token(), person.memberId()).statusCode(403);

        assertEquals(0, Mailpit.emailCountTo(person.email()));
    }

    @Test
    void aPlainMemberIsRefused() throws SQLException {
        final var person = memberWithLogin("member", CLUB_A);

        sendSetupEmail(TestRealm.MEMBER_A.token(), person.memberId()).statusCode(403);

        assertEquals(0, Mailpit.emailCountTo(person.email()));
    }

    @Test
    void aGuardianIsRefused() throws SQLException {
        final var child = memberWithLogin("member", CLUB_A);
        final var guardian = memberWithLogin("member", CLUB_C);
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(Map.of("email", guardian.email()))
                .post(MEMBERS + "/{id}/guardians", child.memberId())
                .then().statusCode(201);

        sendSetupEmail(guardian.person().token(), child.memberId()).statusCode(403);

        assertEquals(0, Mailpit.emailCountTo(child.email()));
    }

    @Test
    void anUnknownMemberIsNotFound() {
        sendSetupEmail(TestRealm.ADMIN.token(), UUID.randomUUID()).statusCode(404);
    }

    @Test
    void aMemberWithoutALoginIsAConflict() throws SQLException {
        final var id = TestDatabase.insertMemberWithoutLogin(dataSource, "Kim", "Lee", Set.of(CLUB_A));

        sendSetupEmail(TestRealm.ADMIN.token(), id).statusCode(409);
    }

    @Test
    void sendingItTwiceInARowSendsTwoEmails() throws SQLException {
        final var person = memberWithLogin("member", CLUB_A);

        sendSetupEmail(TestRealm.ADMIN.token(), person.memberId()).statusCode(204);
        sendSetupEmail(TestRealm.ADMIN.token(), person.memberId()).statusCode(204);

        awaitEmailCount(person.email(), 2);
    }

    /**
     * A new person with the role and a Member record in the Club. Their Keycloak user is made directly, so no Setup
     * Email has been sent to them yet.
     */
    private PersonWithMember memberWithLogin(String role, UUID club) throws SQLException {
        final var person = TestRealm.newPerson(role);
        final var memberId = TestDatabase.insertMemberWithLogin(dataSource, person.id(), person.username(), Set.of(club));
        return new PersonWithMember(person, memberId);
    }

    private record PersonWithMember(TestRealm.Person person, UUID memberId) {
        String email() {
            return person.username();
        }
    }

    /**
     * Waits a few seconds for Mailpit to have exactly this many emails to the address, and fails if it doesn't.
     */
    private static void awaitEmailCount(String email, int expected) {
        final var deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (Mailpit.emailCountTo(email) < expected && Instant.now().isBefore(deadline)) {
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        assertEquals(expected, Mailpit.emailCountTo(email));
    }

    private static ValidatableResponse sendSetupEmail(String token, UUID id) {
        return given()
                .auth().oauth2(token)
                .post(MEMBERS + "/{id}/setup-email", id)
                .then();
    }
}
