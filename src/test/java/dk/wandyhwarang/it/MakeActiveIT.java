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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dk.wandyhwarang.it.TestRealm.CLUB_A;
import static dk.wandyhwarang.it.TestRealm.CLUB_C;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Making a Former Member Active again, over HTTP against real Postgres, Keycloak and Mailpit (ADR 0007). They keep
 * their id, Clubs and history, and may be given a login on the way.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class MakeActiveIT {
    private static final String MEMBERS = "/api/v1/members";
    private static final String PASSWORD = "secret";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void anAdminMakesAFormerMemberActiveWithALoginAndTheSetupEmailIsSent() {
        final var id = addFormer(null, CLUB_A);
        final var email = MemberRequests.newEmail();

        makeActive(TestRealm.ADMIN.token(), id, Map.of("email", email))
                .statusCode(200)
                .body("id", equalTo(id))
                .body("status", equalTo("ACTIVE"))
                .body("email", equalTo(email))
                .body("role", equalTo("member"))
                .body("setupEmailSent", equalTo(true));

        assertTrue(KeycloakTestSupport.userExists(email));
        Mailpit.setupEmailTo(email).assertLinksBackToTheApp();
        KeycloakTestSupport.setPassword(email, PASSWORD);
        given()
                .auth().oauth2(KeycloakTestSupport.tokenFor(email, PASSWORD))
                .get("/api/v1/profile")
                .then().statusCode(200)
                .body("id", equalTo(id))
                .body("status", equalTo("ACTIVE"))
                .body("clubs.id", contains(CLUB_A.toString()));
    }

    @Test
    void withoutAnEmailTheFormerMemberBecomesActiveWithoutALoginAndLosesTheirEmail() {
        final var contact = MemberRequests.newEmail();
        final var id = addFormer(contact, CLUB_A);
        final var users = KeycloakTestSupport.userCount();

        makeActive(TestRealm.ADMIN.token(), id, null)
                .statusCode(200)
                .body("id", equalTo(id))
                .body("status", equalTo("ACTIVE"))
                .body("email", nullValue())
                .body("$", not(hasKey("role")))
                .body("$", not(hasKey("setupEmailSent")));
        makeActive(TestRealm.ADMIN.token(), addFormer(null, CLUB_A), Map.of())
                .statusCode(200)
                .body("status", equalTo("ACTIVE"));

        assertEquals(users, KeycloakTestSupport.userCount());
        assertEquals(0, Mailpit.emailCountTo(contact));
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(200)
                .body("status", equalTo("ACTIVE"))
                .body("email", nullValue());
    }

    @Test
    void aBlankEmailCountsAsNoneSoTheFormerMemberBecomesActiveWithoutALogin() {
        final var contact = MemberRequests.newEmail();
        final var id = addFormer(contact, CLUB_A);
        final var users = KeycloakTestSupport.userCount();

        makeActive(TestRealm.ADMIN.token(), id, Map.of("email", " "))
                .statusCode(200)
                .body("status", equalTo("ACTIVE"))
                .body("email", nullValue())
                .body("$", not(hasKey("setupEmailSent")));

        assertEquals(users, KeycloakTestSupport.userCount());
    }

    @Test
    void theEmailTheyKeptToBeReachedByCanBecomeTheirLogin() {
        final var email = MemberRequests.newEmail();
        final var id = addFormer(email, CLUB_A);

        makeActive(TestRealm.ADMIN.token(), id, Map.of("email", email.toUpperCase()))
                .statusCode(200)
                .body("status", equalTo("ACTIVE"))
                .body("setupEmailSent", equalTo(true));

        assertTrue(KeycloakTestSupport.userExists(email));
        Mailpit.setupEmailTo(email);
    }

    @Test
    void anEmailAnotherMemberOrKeycloakUserHasIsAConflictAndTheMemberStaysFormer() {
        final var contact = MemberRequests.newEmail();
        final var id = addFormer(contact, CLUB_A);
        final var otherFormer = MemberRequests.newEmail();
        addFormer(otherFormer, CLUB_A);
        final var users = KeycloakTestSupport.userCount();

        makeActive(TestRealm.ADMIN.token(), id, Map.of("email", TestRealm.MEMBER_A.username().toUpperCase()))
                .statusCode(409);
        makeActive(TestRealm.ADMIN.token(), id, Map.of("email", otherFormer))
                .statusCode(409);
        makeActive(TestRealm.ADMIN.token(), id, Map.of("email", TestRealm.newPerson("member").username()))
                .statusCode(409);

        assertEquals(users + 1, KeycloakTestSupport.userCount());
        assertFalse(KeycloakTestSupport.userExists(otherFormer));
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(200)
                .body("status", equalTo("FORMER"))
                .body("email", equalTo(contact))
                .body("$", not(hasKey("role")));
    }

    @Test
    void anActiveMemberIsAConflict() {
        final var users = KeycloakTestSupport.userCount();
        final var email = MemberRequests.newEmail();

        makeActive(TestRealm.ADMIN.token(), MemberRequests.createWithoutLogin(CLUB_A), Map.of("email", email))
                .statusCode(409);
        makeActive(TestRealm.ADMIN.token(), TestRealm.MEMBER_A.id().toString(), null)
                .statusCode(409);

        assertEquals(users, KeycloakTestSupport.userCount());
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBERS + "/{id}", TestRealm.MEMBER_A.id())
                .then().statusCode(200)
                .body("email", equalTo(TestRealm.MEMBER_A.username()))
                .body("role", equalTo("member"));
    }

    @Test
    void anInstructorMakesFormerMembersOfTheirOwnClubsActiveAndNobodyElse() {
        final var own = addFormer(null, CLUB_A);
        final var outside = addFormer(null, CLUB_C);
        final var email = MemberRequests.newEmail();

        makeActive(TestRealm.INSTRUCTOR_AB.token(), own, Map.of("email", email))
                .statusCode(200)
                .body("status", equalTo("ACTIVE"))
                .body("setupEmailSent", equalTo(true));
        makeActive(TestRealm.INSTRUCTOR_AB.token(), outside, null).statusCode(403);
        makeActive(TestRealm.MEMBER_BC.token(), outside, null).statusCode(403);

        Mailpit.setupEmailTo(email);
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBERS + "/{id}", outside)
                .then().statusCode(200)
                .body("status", equalTo("FORMER"));
    }

    @Test
    void anAnonymousCallerIsUnauthorizedAndTheMemberStaysFormer() {
        final var id = addFormer(null, CLUB_A);

        given().post(MEMBERS + "/{id}/active", id).then().statusCode(401);
        given()
                .contentType("application/json").body(Map.of("email", MemberRequests.newEmail()))
                .post(MEMBERS + "/{id}/active", id)
                .then().statusCode(401);

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(200)
                .body("status", equalTo("FORMER"));
    }

    @Test
    void aMemberMadeActiveIsEligibleAgainCountingTheTimeTheyWereFormer() {
        final var id = addFormer(null, CLUB_A);
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json")
                .body(Map.of("date", "2025-03-01", "graduatedBy", Set.of(TestRealm.INSTRUCTOR_AB.id()),
                        "beltId", beltId("Black Belt (1. DAN)")))
                .post(MEMBERS + "/{id}/graduation", id)
                .then().statusCode(201);
        assertFalse(eligibleIds().contains(id));

        makeActive(TestRealm.ADMIN.token(), id, null).statusCode(200);

        assertTrue(eligibleIds().contains(id));
    }

    /**
     * The ids of the Members Eligible on a day long after their Graduation, as an Instructor sees them.
     */
    private static List<String> eligibleIds() {
        return given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .queryParam("date", "2030-06-15")
                .get("/api/v1/eligible")
                .then().statusCode(200)
                .extract().jsonPath().getList("id");
    }

    private static UUID beltId(String name) {
        return UUID.fromString(given()
                .auth().oauth2(TestRealm.MEMBER_A.token())
                .get("/api/v1/belts")
                .then().statusCode(200)
                .extract().jsonPath().getString(String.format("find { it.name == '%s' }.id", name)));
    }

    /**
     * Makes the Member Active as whoever the token belongs to, with the body unless it is null.
     */
    private static ValidatableResponse makeActive(String token, String id, Map<String, Object> body) {
        final var request = given().auth().oauth2(token);
        if (body != null) {
            request.contentType("application/json").body(body);
        }
        return request.post(MEMBERS + "/{id}/active", id).then();
    }

    /**
     * Adds a Former Member in the Clubs as an Admin, with the email unless it is null.
     *
     * @return the new Member's id
     */
    private static String addFormer(String email, UUID... clubIds) {
        final var body = new HashMap<>(MemberRequests.memberBodyWithoutEmail(clubIds));
        body.put("status", "FORMER");
        if (email != null) {
            body.put("email", email);
        }
        return given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(body)
                .post(MEMBERS)
                .then().statusCode(201)
                .extract().path("id");
    }
}
