package dk.wandywharang.it;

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

import static dk.wandywharang.it.TestRealm.CLUB_A;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A Member without a login, such as a child looked after by their Guardians, registered over HTTP against real
 * Postgres and Keycloak (ADR 0004). They have no email, no Keycloak user and no Role.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class MemberWithoutLoginIT {
    private static final String MEMBERS = "/api/v1/members";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void anAdminCreatesAMemberWithoutEmailAndNoKeycloakUserIsCreated() {
        final var users = KeycloakTestSupport.userCount();

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(MemberRequests.memberBodyWithoutEmail(CLUB_A))
                .post(MEMBERS)
                .then().statusCode(201)
                .body("firstName", equalTo("Kim"))
                .body("email", nullValue())
                .body("role", nullValue());

        assertEquals(users, KeycloakTestSupport.userCount());
    }

    @Test
    void theirRecordHasNoEmailAndNoRoleAndARoleChangeIsAConflict() {
        final var id = create(TestRealm.ADMIN);
        final var adminToken = TestRealm.ADMIN.token();

        given()
                .auth().oauth2(adminToken)
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(200)
                .body("email", nullValue())
                .body("role", nullValue());
        given()
                .auth().oauth2(adminToken)
                .contentType("application/json").body(Map.of("role", "instructor"))
                .put(MEMBERS + "/{id}/role", id)
                .then().statusCode(409);
    }

    @Test
    void anInstructorCreatesListsAndEditsAMemberWithoutEmailInTheirClub() {
        final var users = KeycloakTestSupport.userCount();
        final var id = create(TestRealm.INSTRUCTOR_AB);
        final var token = TestRealm.INSTRUCTOR_AB.token();

        assertEquals(users, KeycloakTestSupport.userCount());
        given()
                .auth().oauth2(token)
                .get(MEMBERS)
                .then().statusCode(200)
                .body("id", hasItem(id));
        given()
                .auth().oauth2(token)
                .contentType("application/json").body(Map.of(
                        "firstName", "Sam",
                        "lastName", "Lee",
                        "address", Map.of("street", "Main Street 1", "city", "Aarhus", "zipCode", "8000")))
                .put(MEMBERS + "/{id}", id)
                .then().statusCode(200)
                .body("firstName", equalTo("Sam"))
                .body("email", nullValue());
    }

    @Test
    void aMemberWithoutEmailCannotBeGivenARoleAboveMember() {
        final var users = KeycloakTestSupport.userCount();
        final var body = new HashMap<>(MemberRequests.memberBodyWithoutEmail(CLUB_A));
        body.put("role", "instructor");

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(body)
                .post(MEMBERS)
                .then().statusCode(400);

        assertEquals(users, KeycloakTestSupport.userCount());
    }

    @Test
    void aBlankEmailCountsAsNone() {
        final var body = new HashMap<>(MemberRequests.memberBodyWithoutEmail(CLUB_A));
        body.put("email", "");

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(body)
                .post(MEMBERS)
                .then().statusCode(201)
                .body("email", nullValue());
    }

    @Test
    void theyCanBeGradedAndShowOnTheEligibleList() {
        final var id = create(TestRealm.ADMIN);
        final var dan = beltId("Black Belt (1. DAN)");

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json")
                .body(Map.of("date", "2025-03-01", "graduatedBy", Set.of(TestRealm.INSTRUCTOR_AB.id()), "beltId", dan))
                .post(MEMBERS + "/{id}/graduation", id)
                .then().statusCode(201);

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .queryParam("date", "2030-06-15")
                .get("/api/v1/eligible")
                .then().statusCode(200)
                .body("id", hasItem(id));
    }

    @Test
    void deletingThemSucceedsWithoutKeycloak() {
        final var id = create(TestRealm.ADMIN);
        final var adminToken = TestRealm.ADMIN.token();
        final var users = KeycloakTestSupport.userCount();

        given()
                .auth().oauth2(adminToken)
                .delete(MEMBERS + "/{id}", id)
                .then().statusCode(204);

        assertEquals(users, KeycloakTestSupport.userCount());
        given()
                .auth().oauth2(adminToken)
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(404);
    }

    private static UUID beltId(String name) {
        return UUID.fromString(given()
                .auth().oauth2(TestRealm.MEMBER_A.token())
                .get("/api/v1/belts")
                .then().statusCode(200)
                .extract().jsonPath().getString(String.format("find { it.name == '%s' }.id", name)));
    }

    /**
     * Creates a Member without a login in Club A over the API.
     *
     * @return the new Member's id
     */
    private static String create(TestRealm.Person creator) {
        return given()
                .auth().oauth2(creator.token())
                .contentType("application/json").body(MemberRequests.memberBodyWithoutEmail(CLUB_A))
                .post(MEMBERS)
                .then().statusCode(201)
                .extract().path("id");
    }
}
