package dk.wandywharang.it;

import dk.wandywharang.service.RegisterException;
import dk.wandywharang.service.RegisterService;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.mockito.InjectSpy;
import io.smallrye.mutiny.Uni;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dk.wandywharang.it.TestRealm.CLUB_A;
import static dk.wandywharang.it.TestRealm.CLUB_C;
import static io.restassured.RestAssured.given;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Giving a Member without a login their own login, over HTTP against real Postgres and Keycloak (ADR 0004). The
 * Member keeps their id, so everything that points at it stays theirs.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class GiveLoginIT {
    private static final String MEMBERS = "/api/v1/members";
    private static final String LOOKED_AFTER = "/api/v1/profile/looked-after/{id}";
    private static final String PASSWORD = "secret";

    @Inject
    DataSource dataSource;
    @InjectSpy
    RegisterService registerService;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void anAdminGivesALoginAndTheMemberLogsInToTheirProfileAsAPlainMember() {
        final var id = createWithoutLogin();
        final var email = MemberRequests.newEmail();

        giveLogin(TestRealm.ADMIN.token(), id, email)
                .statusCode(200)
                .body("id", equalTo(id))
                .body("email", equalTo(email))
                .body("role", equalTo("member"));

        assertTrue(KeycloakTestSupport.userExists(email));
        KeycloakTestSupport.setPassword(email, PASSWORD);
        given()
                .auth().oauth2(KeycloakTestSupport.tokenFor(email, PASSWORD))
                .get("/api/v1/profile")
                .then().statusCode(200)
                .body("id", equalTo(id))
                .body("email", equalTo(email))
                .body("clubs.id", contains(CLUB_A.toString()));
    }

    @Test
    void whenReadingTheNewRoleFailsTheLinkIsRolledBackAndTheKeycloakUserRemoved() {
        final var id = createWithoutLogin();
        final var email = MemberRequests.newEmail();
        doReturn(Uni.createFrom().failure(new RegisterException(500, "Keycloak down")))
                .when(registerService).role(anyString());

        giveLogin(TestRealm.ADMIN.token(), id, email).statusCode(502);

        assertFalse(KeycloakTestSupport.userExists(email));
        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(200)
                .body("email", nullValue());
    }

    @Test
    void anInstructorGivesALoginToAMemberOfTheirClubButNotOutsideIt() {
        final var id = createWithoutLogin(CLUB_A);
        final var outside = createWithoutLogin(CLUB_C);
        final var email = MemberRequests.newEmail();
        final var token = TestRealm.INSTRUCTOR_AB.token();

        giveLogin(token, id, email)
                .statusCode(200)
                .body("id", equalTo(id))
                .body("email", equalTo(email));
        giveLogin(token, outside, MemberRequests.newEmail()).statusCode(403);

        assertTrue(KeycloakTestSupport.userExists(email));
    }

    @Test
    void aGuardianGivesALoginAndStaysTheGuardianOfTheMemberWhoKeepsEverything() throws SQLException {
        final var id = createWithoutLogin(CLUB_A);
        final var guardian = guardianOf(id);
        final var email = MemberRequests.newEmail();
        final var dan = beltId("Black Belt (1. DAN)");
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json")
                .body(Map.of("date", "2025-03-01", "graduatedBy", Set.of(TestRealm.INSTRUCTOR_AB.id()), "beltId", dan))
                .post(MEMBERS + "/{id}/graduation", id)
                .then().statusCode(201);

        given()
                .auth().oauth2(guardian.token())
                .contentType("application/json").body(Map.of("email", email))
                .post(LOOKED_AFTER + "/login", id)
                .then().statusCode(200)
                .body("id", equalTo(id))
                .body("email", equalTo(email))
                .body("guardians.id", contains(guardian.memberId().toString()));

        KeycloakTestSupport.setPassword(email, PASSWORD);
        given()
                .auth().oauth2(KeycloakTestSupport.tokenFor(email, PASSWORD))
                .get("/api/v1/profile")
                .then().statusCode(200)
                .body("id", equalTo(id))
                .body("clubs.id", contains(CLUB_A.toString()))
                .body("graduation.belt.id", equalTo(dan.toString()))
                .body("guardians.id", contains(guardian.memberId().toString()));
        given()
                .auth().oauth2(guardian.token())
                .get(LOOKED_AFTER, id)
                .then().statusCode(200)
                .body("email", equalTo(email));
    }

    @Test
    void anyoneButTheMembersGuardiansGetsNotFoundOnTheGuardianPath() {
        final var id = createWithoutLogin(CLUB_A);

        for (final var person : List.of(TestRealm.MEMBER_A, TestRealm.INSTRUCTOR_AB)) {
            given()
                    .auth().oauth2(person.token())
                    .contentType("application/json").body(Map.of("email", MemberRequests.newEmail()))
                    .post(LOOKED_AFTER + "/login", id)
                    .then().statusCode(404);
        }
        given()
                .auth().oauth2(TestRealm.MEMBER_A.token())
                .contentType("application/json").body(Map.of("email", MemberRequests.newEmail()))
                .post(MEMBERS + "/{id}/login", id)
                .then().statusCode(403);
    }

    @Test
    void aMemberWhoAlreadyHasALoginIsAConflict() throws SQLException {
        final var id = createWithoutLogin(CLUB_A);
        final var guardian = guardianOf(id);
        giveLogin(TestRealm.ADMIN.token(), id, MemberRequests.newEmail()).statusCode(200);
        final var users = KeycloakTestSupport.userCount();

        giveLogin(TestRealm.ADMIN.token(), id, MemberRequests.newEmail()).statusCode(409);
        given()
                .auth().oauth2(guardian.token())
                .contentType("application/json").body(Map.of("email", MemberRequests.newEmail()))
                .post(LOOKED_AFTER + "/login", id)
                .then().statusCode(409);
        giveLogin(TestRealm.ADMIN.token(), TestRealm.MEMBER_A.id().toString(), MemberRequests.newEmail())
                .statusCode(409);

        assertEquals(users, KeycloakTestSupport.userCount());
    }

    @Test
    void anEmailAnotherMemberHasIsAConflictInAnyCase() {
        final var id = createWithoutLogin(CLUB_A);
        final var users = KeycloakTestSupport.userCount();

        giveLogin(TestRealm.ADMIN.token(), id, TestRealm.MEMBER_A.username().toUpperCase()).statusCode(409);

        assertEquals(users, KeycloakTestSupport.userCount());
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(200)
                .body("email", nullValue());
    }

    @Test
    void anEmailOfAKeycloakUserWithoutAMemberIsAConflict() {
        final var id = createWithoutLogin(CLUB_A);
        final var person = TestRealm.newPerson("member");

        giveLogin(TestRealm.ADMIN.token(), id, person.username()).statusCode(409);
    }

    @Test
    void aMissingOrBlankEmailIsABadRequest() {
        final var id = createWithoutLogin(CLUB_A);
        final var token = TestRealm.ADMIN.token();

        giveLogin(token, id, " ").statusCode(400);
        given()
                .auth().oauth2(token)
                .contentType("application/json").body(Map.of())
                .post(MEMBERS + "/{id}/login", id)
                .then().statusCode(400);
        given()
                .auth().oauth2(token)
                .contentType("application/json")
                .post(MEMBERS + "/{id}/login", id)
                .then().statusCode(400);
    }

    /**
     * A new person with a Member record in Club C, linked as the Guardian of the Member by an Admin.
     */
    private Guardian guardianOf(String id) throws SQLException {
        final var person = TestRealm.newPerson("member");
        final var memberId = TestDatabase.insertMemberWithLogin(dataSource, person.id(), person.username(), Set.of(CLUB_C));
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(Map.of("email", person.username()))
                .post(MEMBERS + "/{id}/guardians", id)
                .then().statusCode(201);
        return new Guardian(person, memberId);
    }

    /**
     * A Guardian who can log in, with the id of their Member record, which is not their login.
     */
    private record Guardian(TestRealm.Person person, UUID memberId) {
        String token() {
            return person.token();
        }
    }

    private static UUID beltId(String name) {
        return UUID.fromString(given()
                .auth().oauth2(TestRealm.MEMBER_A.token())
                .get("/api/v1/belts")
                .then().statusCode(200)
                .extract().jsonPath().getString(String.format("find { it.name == '%s' }.id", name)));
    }

    private static ValidatableResponse giveLogin(String token, String id, String email) {
        return given()
                .auth().oauth2(token)
                .contentType("application/json").body(Map.of("email", email))
                .post(MEMBERS + "/{id}/login", id)
                .then();
    }

    /**
     * Creates a Member without a login in the Club, Club A by default, over the API, as an Admin.
     *
     * @return the new Member's id
     */
    private static String createWithoutLogin() {
        return createWithoutLogin(CLUB_A);
    }

    private static String createWithoutLogin(UUID club) {
        return given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(MemberRequests.memberBodyWithoutEmail(club))
                .post(MEMBERS)
                .then().statusCode(201)
                .extract().path("id");
    }
}
