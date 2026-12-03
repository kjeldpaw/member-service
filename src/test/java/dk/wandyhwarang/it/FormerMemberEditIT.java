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
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dk.wandyhwarang.it.MemberRequests.newEmail;
import static dk.wandyhwarang.it.TestRealm.CLUB_A;
import static dk.wandyhwarang.it.TestRealm.CLUB_B;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Admins and Instructors keep a Former Member's record up to date over HTTP against real Postgres, Keycloak and
 * Mailpit (ADR 0007). A Former Member has no login, so their email is only a contact address, and anything that needs
 * a login, a Role or a Guardian link is refused.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class FormerMemberEditIT {
    private static final String MEMBERS = "/api/v1/members";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void anInstructorChangesAFormerMembersEmailDirectlyWithoutALoginOrAnEmailToVerifyIt() {
        final var id = createFormer(newEmail(), CLUB_A);
        final var users = KeycloakTestSupport.userCount();
        final var email = newEmail();

        update(TestRealm.INSTRUCTOR_AB.token(), id, "Ole", email)
                .statusCode(200)
                .body("email", equalTo(email))
                .body("firstName", equalTo("Ole"))
                .body("status", equalTo("FORMER"));

        get(id).body("email", equalTo(email));
        assertEquals(users, KeycloakTestSupport.userCount());
        assertEquals(0, Mailpit.emailCountTo(email));
    }

    @Test
    void aBlankEmailClearsAFormerMembersEmail() {
        final var id = createFormer(newEmail(), CLUB_A);

        update(TestRealm.ADMIN.token(), id, "Ole", "")
                .statusCode(200)
                .body("email", nullValue());

        get(id).body("email", nullValue());
    }

    @Test
    void noEmailLeavesAFormerMembersEmailAsItIs() {
        final var email = newEmail();
        final var id = createFormer(email, CLUB_A);

        update(TestRealm.ADMIN.token(), id, "Ole", null)
                .statusCode(200)
                .body("email", equalTo(email))
                .body("firstName", equalTo("Ole"));

        get(id).body("email", equalTo(email));
    }

    @Test
    void anEmailAnotherMemberHasIsAConflictThatChangesNothing() {
        final var email = newEmail();
        final var id = createFormer(email, CLUB_A);
        final var otherFormer = newEmail();
        createFormer(otherFormer, CLUB_A);

        update(TestRealm.ADMIN.token(), id, "Ole", TestRealm.MEMBER_A.username().toUpperCase()).statusCode(409);
        update(TestRealm.ADMIN.token(), id, "Ole", otherFormer).statusCode(409);

        get(id).body("email", equalTo(email)).body("firstName", equalTo("Kim"));
    }

    @Test
    void aFormerMemberKeepsTheirEmailInAnotherCase() {
        final var email = newEmail();
        final var id = createFormer(email, CLUB_A);

        update(TestRealm.ADMIN.token(), id, "Ole", email.toUpperCase())
                .statusCode(200)
                .body("email", equalTo(email.toUpperCase()));
    }

    @Test
    void aFormerMemberCannotBeGivenALogin() {
        final var id = createFormer(null, CLUB_A);
        final var users = KeycloakTestSupport.userCount();
        final var email = newEmail();

        MemberRequests.giveLogin(TestRealm.ADMIN.token(), id, email).statusCode(409);

        assertEquals(users, KeycloakTestSupport.userCount());
        assertEquals(0, Mailpit.emailCountTo(email));
        get(id).body("email", nullValue()).body("status", equalTo("FORMER"));
    }

    @Test
    void aFormerMemberIsSentNoSetupEmail() {
        final var email = newEmail();
        final var id = createFormer(email, CLUB_A);

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .post(MEMBERS + "/{id}/setup-email", id)
                .then().statusCode(409);

        assertEquals(0, Mailpit.emailCountTo(email));
    }

    @Test
    void aFormerMembersRoleCannotBeChanged() {
        final var id = createFormer(newEmail(), CLUB_A);

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(Map.of("role", "instructor"))
                .put(MEMBERS + "/{id}/role", id)
                .then().statusCode(409);

        get(id).body("$", not(hasKey("role")));
    }

    @Test
    void aFormerMemberIsNeitherLookedAfterByAGuardianNorAGuardian() {
        final var formerEmail = newEmail();
        final var former = UUID.fromString(createFormer(formerEmail, CLUB_A));
        final var active = UUID.fromString(MemberRequests.createWithoutLogin(CLUB_A));

        GuardiansIT.linkGuardian(TestRealm.INSTRUCTOR_AB.token(), former, TestRealm.MEMBER_A.username())
                .statusCode(409);
        GuardiansIT.linkGuardian(TestRealm.INSTRUCTOR_AB.token(), active, formerEmail)
                .statusCode(409);

        get(former.toString()).body("guardians", empty());
        get(active.toString()).body("guardians", empty());
    }

    @Test
    void anInstructorChangesAFormerMembersClubsButNotTheirLast() {
        final var id = createFormer(null, CLUB_A);

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .put(MEMBERS + "/{id}/clubs/{clubId}", id, CLUB_B)
                .then().statusCode(200)
                .body("clubs.id", containsInAnyOrder(CLUB_A.toString(), CLUB_B.toString()));
        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .delete(MEMBERS + "/{id}/clubs/{clubId}", id, CLUB_A)
                .then().statusCode(200)
                .body("clubs.id", contains(CLUB_B.toString()));
        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .delete(MEMBERS + "/{id}/clubs/{clubId}", id, CLUB_B)
                .then().statusCode(409);
    }

    @Test
    void anInstructorAddsChangesAndRemovesAFormerMembersReferences() {
        final var id = createFormer(null, CLUB_A);

        final var reference = given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .contentType("application/json").body(Map.of("type", "KukkiWon", "reference", "K-1"))
                .post(MEMBERS + "/{id}/reference", id)
                .then().statusCode(201)
                .body("references.reference", contains("K-1"))
                .extract().<String>path("references[0].id");
        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .contentType("application/json").body(Map.of("reference", "K-2"))
                .put(MEMBERS + "/{id}/reference/{referenceId}", id, reference)
                .then().statusCode(200)
                .body("references.reference", contains("K-2"));
        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .delete(MEMBERS + "/{id}/reference/{referenceId}", id, reference)
                .then().statusCode(200)
                .body("references", empty());
    }

    @Test
    void anInstructorAddsChangesAndRemovesAFormerMembersGraduations() throws SQLException {
        final var id = createFormer(null, CLUB_A);
        final var belt = TestDatabase.insertBelt(dataSource, "Test Belt " + UUID.randomUUID(), 100);

        final var graduation = given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .contentType("application/json")
                .body(Map.of("date", "2001-06-01", "graduatedBy", Set.of(TestRealm.INSTRUCTOR_AB.id()), "beltId", belt))
                .post(MEMBERS + "/{id}/graduation", id)
                .then().statusCode(201)
                .body("graduation.date", equalTo("2001-06-01"))
                .extract().<String>path("graduation.id");
        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .contentType("application/json")
                .body(Map.of("date", "2002-06-01", "graduatedBy", Set.of(TestRealm.INSTRUCTOR_AB.id()), "beltId", belt))
                .put(MEMBERS + "/{id}/graduation/{graduationId}", id, graduation)
                .then().statusCode(200)
                .body("graduation.date", equalTo("2002-06-01"));
        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .delete(MEMBERS + "/{id}/graduation/{graduationId}", id, graduation)
                .then().statusCode(200)
                .body("graduation", nullValue());
    }

    @Test
    void theExaminerLookupFindsFormerMembersMarkedFormer() throws SQLException {
        final var lastName = "Former" + Long.toString(System.nanoTime(), 36);
        final var former = createFormer(null, lastName, CLUB_A);
        final var active = TestDatabase.insertNewMember(dataSource, "Jun", lastName, Set.of(CLUB_A));

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .queryParam("q", lastName)
                .get("/api/v1/examiners")
                .then().statusCode(200)
                .body("id", containsInAnyOrder(former, active.toString()))
                .body(formerPath(former), equalTo(true))
                .body(formerPath(active.toString()), equalTo(false));
    }

    @Test
    void aGraduationShowsAFormerExaminerMarkedFormer() throws SQLException {
        final var graduate = createFormer(null, CLUB_A);
        final var former = createFormer(null, CLUB_A);
        final var belt = TestDatabase.insertBelt(dataSource, "Test Belt " + UUID.randomUUID(), 100);

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .contentType("application/json")
                .body(Map.of("date", "2001-06-01", "graduatedBy", Set.of(former, TestRealm.INSTRUCTOR_AB.id()),
                        "beltId", belt))
                .post(MEMBERS + "/{id}/graduation", graduate)
                .then().statusCode(201)
                .body("graduation.graduatedBy." + formerPath(former), equalTo(true))
                .body("graduation.graduatedBy." + formerPath(TestRealm.INSTRUCTOR_AB.id().toString()), equalTo(false));
        get(graduate).body("graduation.graduatedBy." + formerPath(former), equalTo(true));
    }

    private static String formerPath(String id) {
        return String.format("find { it.id == '%s' }.former", id);
    }

    private static ValidatableResponse update(String token, String id, String firstName, String email) {
        final var body = new HashMap<String, Object>();
        body.put("firstName", firstName);
        body.put("lastName", "Lee");
        body.put("address", Map.of("street", "Main Street 1", "city", "Aarhus", "zipCode", "8000"));
        body.put("email", email);
        return given()
                .auth().oauth2(token)
                .contentType("application/json").body(body)
                .put(MEMBERS + "/{id}", id)
                .then();
    }

    private static ValidatableResponse get(String id) {
        return given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBERS + "/{id}", id)
                .then().statusCode(200);
    }

    /**
     * Adds a Former Member to the Clubs over the API as an Admin, with the email unless it is null.
     *
     * @return their id
     */
    private static String createFormer(String email, UUID... clubIds) {
        return createFormer(email, "Lee", clubIds);
    }

    /**
     * Adds a Former Member with the last name to the Clubs over the API as an Admin, with the email unless it is null.
     *
     * @return their id
     */
    private static String createFormer(String email, String lastName, UUID... clubIds) {
        final var body = new HashMap<>(MemberRequests.memberBodyWithoutEmail(clubIds));
        body.put("lastName", lastName);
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
