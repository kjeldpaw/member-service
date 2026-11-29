package dk.wandywharang.it;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dk.wandywharang.it.TestRealm.CLUB_A;
import static dk.wandywharang.it.TestRealm.CLUB_C;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A Member's login is linked to them separately from their id (ADR 0004). These people log in with a Keycloak user
 * whose id is not the id of their Member record, as for a Member who got their login after they were registered.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class LoginLinkIT {
    private static final String PROFILE = "/api/v1/profile";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void aMemberWhoseLoginIsNotTheirIdGetsTheirProfile() throws SQLException {
        final var person = TestRealm.newPerson("member");
        final var id = TestDatabase.insertMemberWithLogin(dataSource, person.id(), person.username(), Set.of(CLUB_A));

        given()
                .auth().oauth2(person.token())
                .get(PROFILE)
                .then().statusCode(200)
                .body("id", equalTo(id.toString()))
                .body("id", not(equalTo(person.id().toString())))
                .body("email", equalTo(person.username()));
    }

    @Test
    void anInstructorWhoseLoginIsNotTheirIdManagesTheMembersOfTheirClub() throws SQLException {
        final var person = TestRealm.newPerson("instructor");
        TestDatabase.insertMemberWithLogin(dataSource, person.id(), person.username(), Set.of(CLUB_A));
        final var ownClubMember = TestDatabase.insertNewMember(dataSource, "Own", "Club", Set.of(CLUB_A));
        final var otherClubMember = TestDatabase.insertNewMember(dataSource, "Other", "Club", Set.of(CLUB_C));
        final var token = person.token();

        given()
                .auth().oauth2(token)
                .get("/api/v1/members")
                .then().statusCode(200)
                .body("id", hasItem(ownClubMember.toString()));
        given()
                .auth().oauth2(token)
                .contentType("application/json").body(MemberRequests.updateBody("Sam", TestDatabase.emailOf(ownClubMember)))
                .put("/api/v1/members/{id}", ownClubMember)
                .then().statusCode(200)
                .body("firstName", equalTo("Sam"));
        given()
                .auth().oauth2(token)
                .get("/api/v1/members/{id}", otherClubMember)
                .then().statusCode(404);
    }

    @Test
    void anAdminChangesAndSeesTheRoleOfAMemberWhoseLoginIsNotTheirId() throws SQLException {
        final var person = TestRealm.newPerson("member");
        final var id = TestDatabase.insertMemberWithLogin(dataSource, person.id(), person.username(), Set.of(CLUB_A));
        final var adminToken = TestRealm.ADMIN.token();

        changeRole(adminToken, id, "instructor", 200);

        assertEquals(Set.of("member", "instructor"), roleRealmRolesOf(person.id()));
        given()
                .auth().oauth2(adminToken)
                .get("/api/v1/members/{id}", id)
                .then().statusCode(200)
                .body("role", equalTo("instructor"));
    }

    @Test
    void anAdminWhoseLoginIsNotTheirIdCannotChangeTheirOwnRole() throws SQLException {
        final var person = TestRealm.newPerson("admin");
        final var id = TestDatabase.insertMemberWithLogin(dataSource, person.id(), person.username(), Set.of(CLUB_A));
        final var before = roleRealmRolesOf(person.id());

        changeRole(person.token(), id, "member", 403);

        assertEquals(before, roleRealmRolesOf(person.id()));
    }

    @Test
    void deletingAMemberWhoseLoginIsNotTheirIdRemovesTheirKeycloakUser() throws SQLException {
        final var person = TestRealm.newPerson("member");
        final var id = TestDatabase.insertMemberWithLogin(dataSource, person.id(), person.username(), Set.of(CLUB_A));

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .delete("/api/v1/members/{id}", id)
                .then().statusCode(204);

        assertFalse(KeycloakTestSupport.userExists(person.username()));
    }

    @Test
    void deletingAMemberWithoutALoginTouchesNoKeycloakUser() throws SQLException {
        final var id = TestDatabase.insertMemberWithoutLogin(dataSource, "Kim", "Lee", Set.of(CLUB_A));
        final var adminToken = TestRealm.ADMIN.token();

        given()
                .auth().oauth2(adminToken)
                .delete("/api/v1/members/{id}", id)
                .then().statusCode(204);

        given()
                .auth().oauth2(adminToken)
                .get("/api/v1/members/{id}", id)
                .then().statusCode(404);
    }

    private static void changeRole(String token, UUID id, String role, int status) {
        given()
                .auth().oauth2(token)
                .contentType("application/json").body(Map.of("role", role))
                .put("/api/v1/members/{id}/role", id)
                .then().statusCode(status);
    }

    /**
     * The realm roles of the Keycloak user that decide their Role, leaving out the realm's other default roles.
     */
    private static Set<String> roleRealmRolesOf(UUID keycloakUserId) {
        final var roles = new HashSet<>(KeycloakTestSupport.realmRolesOf(keycloakUserId));
        roles.retainAll(Set.of("member", "instructor", "admin"));
        return roles;
    }
}
