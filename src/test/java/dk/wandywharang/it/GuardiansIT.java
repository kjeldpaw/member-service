package dk.wandywharang.it;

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

import static dk.wandywharang.it.TestRealm.CLUB_A;
import static dk.wandywharang.it.TestRealm.CLUB_C;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;

/**
 * Guardians look after other Members' Profiles (GLOSSARY.md, ADR 0005). {@link TestRealm#INSTRUCTOR_AB} is the
 * Instructor of Club A; Guardians come from Club C, which they don't share.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class GuardiansIT {
    private static final String PROFILE = "/api/v1/profile";
    private static final String LOOKED_AFTER = "/api/v1/profile/looked-after/{id}";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void anInstructorLinksAGuardianFromAnotherClubAndSeesOnlyTheirContactDetails() throws SQLException {
        final var child = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        final var parent = TestDatabase.insertNewMember(dataSource, "Pat", "Lee", Set.of(CLUB_C));
        final var token = TestRealm.INSTRUCTOR_AB.token();

        linkGuardian(token, child, TestDatabase.emailOf(parent))
                .statusCode(201)
                .body("guardians.id", contains(parent.toString()));

        given()
                .auth().oauth2(token)
                .get("/api/v1/members/{id}", child)
                .then().statusCode(200)
                .body("guardians.size()", equalTo(1))
                .body("guardians[0].id", equalTo(parent.toString()))
                .body("guardians[0].firstName", equalTo("Pat"))
                .body("guardians[0].lastName", equalTo("Lee"))
                .body("guardians[0].email", equalTo(TestDatabase.emailOf(parent)))
                .body("guardians[0].keySet()", containsInAnyOrder("id", "firstName", "lastName", "email", "phone"));
        given()
                .auth().oauth2(token)
                .get("/api/v1/members/{id}", parent)
                .then().statusCode(404);
    }

    @Test
    void anInstructorCannotLinkAGuardianForAMemberOutsideTheirClubsOrByAnUnknownEmail() throws SQLException {
        final var outside = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_C));
        final var child = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        final var parent = TestDatabase.insertNewMember(dataSource, "Pat", "Lee", Set.of(CLUB_C));
        final var token = TestRealm.INSTRUCTOR_AB.token();

        linkGuardian(token, outside, TestDatabase.emailOf(parent)).statusCode(404);
        linkGuardian(token, child, MemberRequests.newEmail()).statusCode(404);
        endGuardian(TestRealm.INSTRUCTOR_C.token(), child, parent).statusCode(404);
    }

    @Test
    void aMemberCannotBeTheirOwnGuardian() throws SQLException {
        final var parent = TestDatabase.insertNewMember(dataSource, "Pat", "Lee", Set.of(CLUB_A));

        linkGuardian(TestRealm.INSTRUCTOR_AB.token(), parent, TestDatabase.emailOf(parent)).statusCode(400);
    }

    @Test
    void anInstructorEndsAGuardianship() throws SQLException {
        final var child = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        final var parent = TestDatabase.insertNewMember(dataSource, "Pat", "Lee", Set.of(CLUB_C));
        final var token = TestRealm.INSTRUCTOR_AB.token();
        linkGuardian(token, child, TestDatabase.emailOf(parent)).statusCode(201);

        endGuardian(token, child, parent)
                .statusCode(200)
                .body("guardians", empty());

        given()
                .auth().oauth2(token)
                .get("/api/v1/members/{id}", child)
                .then().statusCode(200)
                .body("guardians", empty());
    }

    @Test
    void aPlainMemberCannotLinkOrEndAGuardian() throws SQLException {
        final var child = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        final var token = TestRealm.MEMBER_A.token();
        linkGuardian(TestRealm.INSTRUCTOR_AB.token(), child, TestRealm.MEMBER_A.username()).statusCode(201);

        linkGuardian(token, child, TestRealm.MEMBER_BC.username()).statusCode(403);
        endGuardian(token, child, TestRealm.MEMBER_A.id()).statusCode(403);
    }

    @Test
    void theProfileListsTheMembersTheCallerLooksAfter() throws SQLException {
        final var parent = TestRealm.newPerson("member");
        TestDatabase.insertMemberWithLogin(dataSource, parent.id(), parent.username(), Set.of(CLUB_C));
        final var older = TestDatabase.insertMemberWithoutLogin(dataSource, "Ada", "Lee", Set.of(CLUB_A));
        final var younger = TestDatabase.insertMemberWithoutLogin(dataSource, "Bo", "Lee", Set.of(CLUB_A));
        final var token = parent.token();

        given()
                .auth().oauth2(token)
                .get(PROFILE)
                .then().statusCode(200)
                .body("lookedAfter", empty());

        linkGuardian(TestRealm.INSTRUCTOR_AB.token(), younger, parent.username()).statusCode(201);
        linkGuardian(TestRealm.ADMIN.token(), older, parent.username()).statusCode(201);

        given()
                .auth().oauth2(token)
                .get(PROFILE)
                .then().statusCode(200)
                .body("lookedAfter.id", contains(older.toString(), younger.toString()))
                .body("lookedAfter.firstName", contains("Ada", "Bo"))
                .body("lookedAfter[0].keySet()", containsInAnyOrder("id", "firstName", "lastName"));

        given()
                .auth().oauth2(token)
                .contentType("application/json").body(Map.of(
                        "firstName", "Pat",
                        "lastName", "Lee",
                        "address", Map.of("street", "New Street 2", "city", "Randers", "zipCode", "8900")))
                .put(PROFILE)
                .then().statusCode(200)
                .body("firstName", equalTo("Pat"))
                .body("lookedAfter.id", contains(older.toString(), younger.toString()));
    }

    @Test
    void aGuardianReadsAndUpdatesTheProfileOfTheMemberTheyLookAfter() throws SQLException {
        final var parent = TestRealm.newPerson("member");
        TestDatabase.insertMemberWithLogin(dataSource, parent.id(), parent.username(), Set.of(CLUB_C));
        final var child = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        linkGuardian(TestRealm.INSTRUCTOR_AB.token(), child, parent.username()).statusCode(201);
        final var token = parent.token();

        given()
                .auth().oauth2(token)
                .get(LOOKED_AFTER, child)
                .then().statusCode(200)
                .body("id", equalTo(child.toString()))
                .body("firstName", equalTo("Kid"))
                .body("clubs.id", contains(CLUB_A.toString()))
                .body("$", not(hasKey("role")));

        given()
                .auth().oauth2(token)
                .contentType("application/json").body(Map.of(
                        "firstName", "Kiddo",
                        "lastName", "Lee",
                        "address", Map.of("street", "New Street 2", "city", "Randers", "zipCode", "8900"),
                        "phone", "12345678",
                        // Not part of a Profile update, so ignored
                        "email", "kid@example.com",
                        "clubIds", Set.of(CLUB_C)))
                .put(LOOKED_AFTER, child)
                .then().statusCode(200)
                .body("firstName", equalTo("Kiddo"))
                .body("phone", equalTo("12345678"))
                .body("email", equalTo(TestDatabase.emailOf(child)))
                .body("clubs.id", contains(CLUB_A.toString()));

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .get("/api/v1/members/{id}", child)
                .then().statusCode(200)
                .body("firstName", equalTo("Kiddo"))
                .body("address.city", equalTo("Randers"));
    }

    @Test
    void anyoneButTheGuardianGetsNotFoundForTheMembersProfile() throws SQLException {
        final var child = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        final var update = Map.of(
                "firstName", "Kiddo",
                "lastName", "Lee",
                "address", Map.of("street", "New Street 2", "city", "Randers", "zipCode", "8900"));

        for (final var person : Set.of(TestRealm.MEMBER_A, TestRealm.INSTRUCTOR_AB)) {
            final var token = person.token();
            given()
                    .auth().oauth2(token)
                    .get(LOOKED_AFTER, child)
                    .then().statusCode(404);
            given()
                    .auth().oauth2(token)
                    .contentType("application/json").body(update)
                    .put(LOOKED_AFTER, child)
                    .then().statusCode(404);
        }
    }

    @Test
    void deletingAGuardianEndsTheGuardianship() throws SQLException {
        final var child = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        final var parent = TestDatabase.insertMemberWithoutLogin(dataSource, "Pat", "Lee", Set.of(CLUB_C));
        final var adminToken = TestRealm.ADMIN.token();
        linkGuardian(adminToken, child, TestDatabase.emailOf(parent)).statusCode(201);

        given()
                .auth().oauth2(adminToken)
                .delete("/api/v1/members/{id}", parent)
                .then().statusCode(204);

        given()
                .auth().oauth2(adminToken)
                .get("/api/v1/members/{id}", child)
                .then().statusCode(200)
                .body("guardians", empty());
    }

    @Test
    void deletingTheMemberTheyLookAfterEndsTheGuardianship() throws SQLException {
        final var parent = TestRealm.newPerson("member");
        TestDatabase.insertMemberWithLogin(dataSource, parent.id(), parent.username(), Set.of(CLUB_C));
        final var child = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        final var adminToken = TestRealm.ADMIN.token();
        linkGuardian(adminToken, child, parent.username()).statusCode(201);

        given()
                .auth().oauth2(adminToken)
                .delete("/api/v1/members/{id}", child)
                .then().statusCode(204);

        given()
                .auth().oauth2(parent.token())
                .get(PROFILE)
                .then().statusCode(200)
                .body("lookedAfter", empty());
    }

    static ValidatableResponse linkGuardian(String token, UUID member, String email) {
        return given()
                .auth().oauth2(token)
                .contentType("application/json").body(Map.of("email", email))
                .post("/api/v1/members/{id}/guardians", member)
                .then();
    }

    static ValidatableResponse endGuardian(String token, UUID member, UUID guardian) {
        return given()
                .auth().oauth2(token)
                .delete("/api/v1/members/{id}/guardians/{guardianId}", member, guardian)
                .then();
    }
}
