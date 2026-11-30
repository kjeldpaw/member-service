package dk.wandyhwarang.it;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Admins managing External Examiners, the people outside Wandy Hwa Rang who can examine Graduations but are not
 * Members (ADR 0006), over HTTP against real Postgres and Keycloak. See {@link MemberLifecycleIT} for how the
 * integration tests run.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class ExternalExaminerIT {
    private static final String EXTERNAL_EXAMINERS = "/api/v1/external-examiners";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void adminCreatesAnExternalExaminerAndReadsItBack() {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();

        final String id = given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(Map.of("firstName", "Hana", "lastName", lastName, "affiliation", "Kukkiwon"))
                .post(EXTERNAL_EXAMINERS)
                .then().statusCode(201)
                .body("firstName", equalTo("Hana"))
                .body("lastName", equalTo(lastName))
                .body("affiliation", equalTo("Kukkiwon"))
                .extract().path("id");

        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS + "/{id}", id)
                .then().statusCode(200)
                .body("", equalTo(Map.of("id", id, "firstName", "Hana", "lastName", lastName,
                        "affiliation", "Kukkiwon")));
    }

    @Test
    void adminListsExternalExaminersSortedByLastNameThenFirstNameWithOrWithoutAffiliation() {
        final var adminToken = TestRealm.ADMIN.token();
        final var name = uniqueName();
        final var later = create(adminToken, Map.of("firstName", "Anna", "lastName", name + "B"));
        final var second = create(adminToken, Map.of("firstName", "Jun", "lastName", name + "A", "affiliation", ""));
        final var first = create(adminToken, Map.of("firstName", "Hana", "lastName", name + "A",
                "affiliation", "Kukkiwon"));

        final List<String> ids = given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS)
                .then().statusCode(200)
                .extract().path("findAll { it.lastName.startsWith('%s') }.id".formatted(name));
        assertEquals(List.of(first, second, later), ids);

        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS + "/{id}", second)
                .then().statusCode(200)
                .body("affiliation", nullValue());
        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS + "/{id}", later)
                .then().statusCode(200)
                .body("affiliation", nullValue());
    }

    @Test
    void twoExternalExaminersMayHaveTheSameName() {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();
        final var fromKukkiwon = create(adminToken, Map.of("firstName", "Hana", "lastName", lastName,
                "affiliation", "Kukkiwon"));
        final var fromElsewhere = create(adminToken, Map.of("firstName", "Hana", "lastName", lastName,
                "affiliation", "Aalborg Taekwondo"));

        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS)
                .then().statusCode(200)
                .body("findAll { it.lastName == '%s' }.id".formatted(lastName),
                        containsInAnyOrder(fromKukkiwon, fromElsewhere));
    }

    @Test
    void adminCorrectsAnExternalExaminersNameAndAffiliation() {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();
        final var id = create(adminToken, Map.of("firstName", "Hanna", "lastName", "Typo",
                "affiliation", "Kukiwon"));

        given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(Map.of("firstName", "Hana", "lastName", lastName, "affiliation", "Kukkiwon"))
                .put(EXTERNAL_EXAMINERS + "/{id}", id)
                .then().statusCode(200)
                .body("", equalTo(Map.of("id", id, "firstName", "Hana", "lastName", lastName,
                        "affiliation", "Kukkiwon")));

        // Without an affiliation, they no longer have one
        given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(Map.of("firstName", "Hana", "lastName", lastName))
                .put(EXTERNAL_EXAMINERS + "/{id}", id)
                .then().statusCode(200);

        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS + "/{id}", id)
                .then().statusCode(200)
                .body("firstName", equalTo("Hana"))
                .body("lastName", equalTo(lastName))
                .body("affiliation", nullValue());
    }

    @Test
    void adminDeletesAnExternalExaminer() {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();
        final var id = create(adminToken, Map.of("firstName", "Hana", "lastName", lastName));

        given()
                .auth().oauth2(adminToken)
                .delete(EXTERNAL_EXAMINERS + "/{id}", id)
                .then().statusCode(204);

        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS + "/{id}", id)
                .then().statusCode(404);
        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS)
                .then().statusCode(200)
                .body("findAll { it.lastName == '%s' }".formatted(lastName), empty());
    }

    @Test
    void anUnknownExternalExaminerIsNotFound() {
        final var adminToken = TestRealm.ADMIN.token();
        final var unknown = UUID.randomUUID();

        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS + "/{id}", unknown)
                .then().statusCode(404);
        given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(Map.of("firstName", "Hana", "lastName", "Kim"))
                .put(EXTERNAL_EXAMINERS + "/{id}", unknown)
                .then().statusCode(404);
        given()
                .auth().oauth2(adminToken)
                .delete(EXTERNAL_EXAMINERS + "/{id}", unknown)
                .then().statusCode(404);
    }

    @Test
    void missingOrBlankNamesAreABadRequestAndNothingIsCreatedOrChanged() {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();
        final var id = create(adminToken, Map.of("firstName", "Hana", "lastName", lastName));
        final List<Map<String, Object>> invalid = List.of(
                Map.of("lastName", lastName, "affiliation", "Kukkiwon"),
                Map.of("firstName", "Jun", "affiliation", "Kukkiwon"),
                Map.of("firstName", " ", "lastName", lastName),
                Map.of("firstName", "Jun", "lastName", ""));

        for (final var body : invalid) {
            given()
                    .auth().oauth2(adminToken)
                    .contentType("application/json").body(body)
                    .post(EXTERNAL_EXAMINERS)
                    .then().statusCode(400);
            given()
                    .auth().oauth2(adminToken)
                    .contentType("application/json").body(body)
                    .put(EXTERNAL_EXAMINERS + "/{id}", id)
                    .then().statusCode(400);
        }

        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS)
                .then().statusCode(200)
                .body("findAll { it.lastName == '%s' }.id".formatted(lastName), contains(id))
                .body("findAll { it.lastName == '%s' }.firstName".formatted(lastName), contains("Hana"));
    }

    @Test
    void instructorsAndPlainMembersAreForbiddenAndAnonymousCallersUnauthorisedOnEveryOperation() {
        final var id = create(TestRealm.ADMIN.token(), Map.of("firstName", "Hana", "lastName", uniqueName()));
        final var body = Map.of("firstName", "Jun", "lastName", "Kim");

        for (final var person : List.of(TestRealm.INSTRUCTOR_AB, TestRealm.MEMBER_A)) {
            final var token = person.token();
            given().auth().oauth2(token).get(EXTERNAL_EXAMINERS).then().statusCode(403);
            given().auth().oauth2(token).contentType("application/json").body(body).post(EXTERNAL_EXAMINERS)
                    .then().statusCode(403);
            given().auth().oauth2(token).get(EXTERNAL_EXAMINERS + "/{id}", id).then().statusCode(403);
            given().auth().oauth2(token).contentType("application/json").body(body)
                    .put(EXTERNAL_EXAMINERS + "/{id}", id).then().statusCode(403);
            given().auth().oauth2(token).delete(EXTERNAL_EXAMINERS + "/{id}", id).then().statusCode(403);
        }

        given().get(EXTERNAL_EXAMINERS).then().statusCode(401);
        given().contentType("application/json").body(body).post(EXTERNAL_EXAMINERS).then().statusCode(401);
        given().get(EXTERNAL_EXAMINERS + "/{id}", id).then().statusCode(401);
        given().contentType("application/json").body(body).put(EXTERNAL_EXAMINERS + "/{id}", id)
                .then().statusCode(401);
        given().delete(EXTERNAL_EXAMINERS + "/{id}", id).then().statusCode(401);

        // Nobody but an Admin changed them
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(EXTERNAL_EXAMINERS + "/{id}", id)
                .then().statusCode(200)
                .body("firstName", equalTo("Hana"));
    }

    @Test
    void externalExaminersAreNeverMembers() {
        final var adminToken = TestRealm.ADMIN.token();
        final var id = create(adminToken, Map.of("firstName", "Hana", "lastName", uniqueName(),
                "affiliation", "Kukkiwon"));

        given()
                .auth().oauth2(adminToken)
                .get("/api/v1/members")
                .then().statusCode(200)
                .body("id", not(hasItem(id)));
        given()
                .auth().oauth2(adminToken)
                .queryParam("date", "2026-06-01")
                .get("/api/v1/eligible")
                .then().statusCode(200)
                .body("id", not(hasItem(id)));
        given()
                .auth().oauth2(adminToken)
                .get("/api/v1/members/{id}", id)
                .then().statusCode(404);
        given()
                .auth().oauth2(adminToken)
                .contentType("application/json").body(Map.of("role", "instructor"))
                .put("/api/v1/members/{id}/role", id)
                .then().statusCode(404);
        given()
                .auth().oauth2(adminToken)
                .contentType("application/json").body(Map.of("email", TestRealm.MEMBER_A.username()))
                .post("/api/v1/members/{id}/guardians", id)
                .then().statusCode(404);
        given()
                .auth().oauth2(TestRealm.MEMBER_A.token())
                .get("/api/v1/profile/looked-after/{id}", id)
                .then().statusCode(404);
    }

    /**
     * Creates an External Examiner over the API as an Admin.
     *
     * @return their id
     */
    private static String create(String adminToken, Map<String, Object> body) {
        return given()
                .auth().oauth2(adminToken)
                .contentType("application/json").body(body)
                .post(EXTERNAL_EXAMINERS)
                .then().statusCode(201)
                .extract().path("id");
    }

    /**
     * A last name no other test uses, so a test can pick out the External Examiners it creates.
     */
    private static String uniqueName() {
        return "External" + Long.toString(System.nanoTime(), 36);
    }
}
