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
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dk.wandyhwarang.it.TestRealm.CLUB_A;
import static dk.wandyhwarang.it.TestRealm.CLUB_C;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;

/**
 * Whoever gives a Member a login learns whether the Setup Email was sent, and only then: every other Member response
 * leaves {@code setupEmailSent} out.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class SetupEmailSentIT {
    private static final String MEMBERS = "/api/v1/members";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void creatingAMemberWithALoginSaysTheSetupEmailWasSent() {
        final var email = MemberRequests.newEmail();

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(MemberRequests.memberBody(email, CLUB_A))
                .post(MEMBERS)
                .then().statusCode(201)
                .body("setupEmailSent", equalTo(true));

        Mailpit.setupEmailTo(email).assertLinksBackToTheApp();
    }

    @Test
    void anAdminGivingALoginIsToldTheSetupEmailWasSent() {
        final var id = createWithoutLogin(CLUB_A);
        final var email = MemberRequests.newEmail();

        giveLogin(TestRealm.ADMIN.token(), id, email)
                .statusCode(200)
                .body("setupEmailSent", equalTo(true));

        Mailpit.setupEmailTo(email).assertLinksBackToTheApp();
    }

    @Test
    void anInstructorGivingALoginIsToldTheSetupEmailWasSent() {
        final var id = createWithoutLogin(CLUB_A);
        final var email = MemberRequests.newEmail();

        giveLogin(TestRealm.INSTRUCTOR_AB.token(), id, email)
                .statusCode(200)
                .body("setupEmailSent", equalTo(true));

        Mailpit.setupEmailTo(email).assertLinksBackToTheApp();
    }

    @Test
    void aGuardianGivingALoginIsToldTheSetupEmailWasSent() throws SQLException {
        final var id = createWithoutLogin(CLUB_A);
        final var guardian = guardianOf(id);
        final var email = MemberRequests.newEmail();

        given()
                .auth().oauth2(guardian.token())
                .contentType("application/json").body(Map.of("email", email))
                .post("/api/v1/profile/looked-after/{id}/login", id)
                .then().statusCode(200)
                .body("setupEmailSent", equalTo(true));

        Mailpit.setupEmailTo(email).assertLinksBackToTheApp();
    }

    @Test
    void creatingAMemberWithoutALoginLeavesItOut() {
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(MemberRequests.memberBodyWithoutEmail(CLUB_A))
                .post(MEMBERS)
                .then().statusCode(201)
                .body("$", not(hasKey("setupEmailSent")));
    }

    @Test
    void readingAndUpdatingAMemberWithALoginLeavesItOut() {
        final var email = MemberRequests.newEmail();
        final var id = MemberRequests.register(email, CLUB_A);

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(200)
                .body("$", not(hasKey("setupEmailSent")));
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(MemberRequests.updateBody("Kimmy", email))
                .put(MEMBERS + "/{id}", id)
                .then().statusCode(200)
                .body("firstName", equalTo("Kimmy"))
                .body("$", not(hasKey("setupEmailSent")));
    }

    private static ValidatableResponse giveLogin(String token, String id, String email) {
        return given()
                .auth().oauth2(token)
                .contentType("application/json").body(Map.of("email", email))
                .post(MEMBERS + "/{id}/login", id)
                .then();
    }

    private static String createWithoutLogin(UUID club) {
        return given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(MemberRequests.memberBodyWithoutEmail(club))
                .post(MEMBERS)
                .then().statusCode(201)
                .extract().path("id");
    }

    /**
     * A new person with a Member record in Club C, linked as the Guardian of the Member by an Admin.
     */
    private TestRealm.Person guardianOf(String id) throws SQLException {
        final var person = TestRealm.newPerson("member");
        TestDatabase.insertMemberWithLogin(dataSource, person.id(), person.username(), Set.of(CLUB_C));
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(Map.of("email", person.username()))
                .post(MEMBERS + "/{id}/guardians", id)
                .then().statusCode(201);
        return person;
    }
}
