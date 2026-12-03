package dk.wandyhwarang.it;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dk.wandyhwarang.it.TestRealm.CLUB_A;
import static dk.wandyhwarang.it.TestRealm.CLUB_C;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Former Members, added directly over HTTP against real Postgres, Keycloak and Mailpit (ADR 0007). They have no login
 * and no Role, may have an email that is only a contact address, and are never Eligible.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class FormerMemberIT {
    private static final String MEMBERS = "/api/v1/members";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void anAdminAddsAFormerMemberWithAnEmailAndNoLoginIsCreated() {
        final var users = KeycloakTestSupport.userCount();
        final var email = MemberRequests.newEmail();

        final var id = given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(formerBody(email, CLUB_A))
                .post(MEMBERS)
                .then().statusCode(201)
                .body("status", equalTo("FORMER"))
                .body("email", equalTo(email))
                .body("$", not(hasKey("role")))
                .body("$", not(hasKey("setupEmailSent")))
                .extract().<String>path("id");

        assertEquals(users, KeycloakTestSupport.userCount());
        assertEquals(0, Mailpit.emailCountTo(email));
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(200)
                .body("status", equalTo("FORMER"))
                .body("email", equalTo(email))
                .body("$", not(hasKey("role")));
    }

    @Test
    void aFormerMemberWithoutAnEmailCanBeAdded() {
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(formerBody(null, CLUB_A))
                .post(MEMBERS)
                .then().statusCode(201)
                .body("status", equalTo("FORMER"))
                .body("email", nullValue());
    }

    @Test
    void aFormerMemberCannotBeGivenARole() {
        final var users = KeycloakTestSupport.userCount();
        final var email = MemberRequests.newEmail();
        final var body = new HashMap<>(formerBody(email, CLUB_A));
        body.put("role", "instructor");

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(body)
                .post(MEMBERS)
                .then().statusCode(400);

        assertEquals(users, KeycloakTestSupport.userCount());
        assertEquals(0, Mailpit.emailCountTo(email));
    }

    @Test
    void aNewMemberIsActiveByDefaultAndTheListShowsActiveAndFormerMembers() {
        final var email = MemberRequests.newEmail();
        final var active = MemberRequests.register(email, CLUB_A);
        final var former = create(TestRealm.INSTRUCTOR_AB, formerBody(null, CLUB_A));

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .get(MEMBERS)
                .then().statusCode(200)
                .body(statusPath(active), equalTo("ACTIVE"))
                .body(statusPath(former), equalTo("FORMER"));
        Mailpit.setupEmailTo(email);
    }

    @Test
    void theProfileCarriesTheStatus() {
        given()
                .auth().oauth2(TestRealm.MEMBER_A.token())
                .get("/api/v1/profile")
                .then().statusCode(200)
                .body("status", equalTo("ACTIVE"));
    }

    @Test
    void anInstructorAddsFormerMembersOnlyToTheirOwnClubsAndAPlainMemberNotAtAll() {
        create(TestRealm.INSTRUCTOR_AB, formerBody(null, CLUB_A));

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .contentType("application/json").body(formerBody(null, CLUB_C))
                .post(MEMBERS)
                .then().statusCode(403);
        given()
                .auth().oauth2(TestRealm.MEMBER_A.token())
                .contentType("application/json").body(formerBody(null, CLUB_A))
                .post(MEMBERS)
                .then().statusCode(403);
    }

    @Test
    void anEmailAnotherMemberHasIsAConflict() {
        final var users = KeycloakTestSupport.userCount();
        final var email = MemberRequests.newEmail();
        create(TestRealm.ADMIN, formerBody(email, CLUB_A));

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(formerBody(TestRealm.MEMBER_A.username(), CLUB_A))
                .post(MEMBERS)
                .then().statusCode(409);
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(formerBody(email.toUpperCase(), CLUB_A))
                .post(MEMBERS)
                .then().statusCode(409);
        assertEquals(users, KeycloakTestSupport.userCount());
    }

    @Test
    void aFormerMemberIsNeverEligibleEvenAfterHoldingTheirBeltLongEnough() {
        final var former = create(TestRealm.ADMIN, formerBody(null, CLUB_A));
        final var active = create(TestRealm.ADMIN, MemberRequests.memberBodyWithoutEmail(CLUB_A));
        final var dan = beltId("Black Belt (1. DAN)");
        graduate(former, dan);
        graduate(active, dan);

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .queryParam("date", "2030-06-15")
                .get("/api/v1/eligible")
                .then().statusCode(200)
                .body("id", hasItem(active))
                .body("id", not(hasItem(former)));
    }

    private static void graduate(String id, UUID belt) {
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json")
                .body(Map.of("date", "2025-03-01", "graduatedBy", Set.of(TestRealm.INSTRUCTOR_AB.id()), "beltId", belt))
                .post(MEMBERS + "/{id}/graduation", id)
                .then().statusCode(201);
    }

    private static UUID beltId(String name) {
        return UUID.fromString(given()
                .auth().oauth2(TestRealm.MEMBER_A.token())
                .get("/api/v1/belts")
                .then().statusCode(200)
                .extract().jsonPath().getString(String.format("find { it.name == '%s' }.id", name)));
    }

    /**
     * Creates a Member over the API as the creator.
     *
     * @return the new Member's id
     */
    private static String create(TestRealm.Person creator, Map<String, Object> body) {
        return given()
                .auth().oauth2(creator.token())
                .contentType("application/json").body(body)
                .post(MEMBERS)
                .then().statusCode(201)
                .extract().path("id");
    }

    private static String statusPath(String id) {
        return String.format("find { it.id == '%s' }.status", id);
    }

    /**
     * A Former Member in the Clubs, with the email unless it is null.
     */
    private static Map<String, Object> formerBody(String email, UUID... clubIds) {
        final var body = new HashMap<>(MemberRequests.memberBodyWithoutEmail(clubIds));
        body.put("status", "FORMER");
        if (email != null) {
            body.put("email", email);
        }
        return body;
    }
}
