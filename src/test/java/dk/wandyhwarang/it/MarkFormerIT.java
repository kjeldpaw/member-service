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
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dk.wandyhwarang.it.MemberRequests.newEmail;
import static dk.wandyhwarang.it.MemberRequests.register;
import static dk.wandyhwarang.it.TestRealm.CLUB_A;
import static dk.wandyhwarang.it.TestRealm.CLUB_B;
import static dk.wandyhwarang.it.TestRealm.CLUB_C;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Marking an Active Member as Former (GLOSSARY.md, ADR 0007): they lose their login, Role and Guardian links, and
 * keep their email as a contact address and all their history.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class MarkFormerIT {
    private static final String MEMBER = "/api/v1/members/{id}";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    static ValidatableResponse markFormer(String token, Object id) {
        return given()
                .auth().oauth2(token)
                .post(MEMBER + "/former", id)
                .then();
    }

    /**
     * A person who can log in with the role, with a Member record in the Clubs.
     */
    private TestRealm.Person newPerson(String role, UUID... clubs) throws SQLException {
        final var person = TestRealm.newPerson(role);
        TestDatabase.ensureMember(dataSource, person.id(), "New", "Person", person.username(), Set.of(clubs));
        return person;
    }

    private static void assertStillActiveWithLogin(TestRealm.Person person) {
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBER, person.id())
                .then().statusCode(200)
                .body("status", equalTo("ACTIVE"));
        assertTrue(KeycloakTestSupport.userExists(person.username()));
    }

    @Test
    void anAdminMarksAnInstructorOrAdminFormer() throws SQLException {
        for (final var role : List.of("instructor", "admin")) {
            final var person = newPerson(role, CLUB_A);

            markFormer(TestRealm.ADMIN.token(), person.id())
                    .statusCode(200)
                    .body("status", equalTo("FORMER"))
                    .body("$", not(hasKey("role")));

            assertFalse(KeycloakTestSupport.userExists(person.username()), role);
        }
    }

    @Test
    void nobodyMarksThemselvesFormer() throws SQLException {
        for (final var role : List.of("instructor", "admin")) {
            final var person = newPerson(role, CLUB_A);

            markFormer(person.token(), person.id()).statusCode(403);

            assertStillActiveWithLogin(person);
        }
    }

    @Test
    void anInstructorMarksAPlainMemberAndAMemberWithoutALoginInTheirClubsFormer() throws SQLException {
        final var plain = newPerson("member", CLUB_B);
        final var withoutLogin = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        final var token = TestRealm.INSTRUCTOR_AB.token();

        markFormer(token, plain.id())
                .statusCode(200)
                .body("status", equalTo("FORMER"))
                .body("email", equalTo(plain.username()));
        markFormer(token, withoutLogin)
                .statusCode(200)
                .body("status", equalTo("FORMER"));

        assertFalse(KeycloakTestSupport.userExists(plain.username()));
    }

    @Test
    void anInstructorCannotMarkAnInstructorOrAdminFormer() throws SQLException {
        for (final var role : List.of("instructor", "admin")) {
            final var person = newPerson(role, CLUB_A);

            markFormer(TestRealm.INSTRUCTOR_AB.token(), person.id()).statusCode(403);

            assertStillActiveWithLogin(person);
        }
    }

    @Test
    void anInstructorCannotMarkAMemberOutsideTheirClubsFormer() throws SQLException {
        final var person = newPerson("member", CLUB_C);

        markFormer(TestRealm.INSTRUCTOR_AB.token(), person.id()).statusCode(403);

        assertStillActiveWithLogin(person);
    }

    @Test
    void aPlainMemberCannotMarkAnyoneFormer() throws SQLException {
        final var person = newPerson("member", CLUB_A);

        markFormer(TestRealm.MEMBER_A.token(), person.id()).statusCode(403);

        assertStillActiveWithLogin(person);
    }

    @Test
    void anAdminMarksAMemberWithALoginFormerAndTheirLoginIsDeletedButTheEmailKept() {
        final var email = newEmail();
        final var id = register(email, CLUB_A);

        markFormer(TestRealm.ADMIN.token(), id)
                .statusCode(200)
                .body("id", equalTo(id))
                .body("status", equalTo("FORMER"))
                .body("email", equalTo(email))
                .body("$", not(hasKey("role")));

        assertFalse(KeycloakTestSupport.userExists(email));
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBER, id)
                .then().statusCode(200)
                .body("status", equalTo("FORMER"))
                .body("email", equalTo(email))
                .body("clubs.id", contains(CLUB_A.toString()))
                .body("$", not(hasKey("role")));
    }

    @Test
    void markingAMemberWithoutALoginTouchesNoKeycloakUser() {
        final var id = MemberRequests.createWithoutLogin(CLUB_A);
        final var users = KeycloakTestSupport.userCount();

        markFormer(TestRealm.ADMIN.token(), id)
                .statusCode(200)
                .body("status", equalTo("FORMER"));

        assertEquals(users, KeycloakTestSupport.userCount());
    }

    @Test
    void markingAGuardianFormerEndsTheirLinksToTheMembersTheyLookAfter() throws SQLException {
        final var parent = TestRealm.newPerson("member");
        final var parentId = TestDatabase.insertMemberWithLogin(dataSource, parent.id(), parent.username(), Set.of(CLUB_C));
        final var child = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        GuardiansIT.linkGuardian(TestRealm.ADMIN.token(), child, parent.username()).statusCode(201);

        markFormer(TestRealm.ADMIN.token(), parentId).statusCode(200);

        assertFalse(KeycloakTestSupport.userExists(parent.username()));
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBER, child)
                .then().statusCode(200)
                .body("guardians", empty());
    }

    @Test
    void markingALookedAfterMemberFormerEndsTheirGuardianLinksAndTheGuardiansProfileNoLongerListsThem()
            throws SQLException {
        final var parent = TestRealm.newPerson("member");
        TestDatabase.insertMemberWithLogin(dataSource, parent.id(), parent.username(), Set.of(CLUB_C));
        final var child = TestDatabase.insertMemberWithoutLogin(dataSource, "Kid", "Lee", Set.of(CLUB_A));
        final var sibling = TestDatabase.insertMemberWithoutLogin(dataSource, "Sib", "Lee", Set.of(CLUB_A));
        GuardiansIT.linkGuardian(TestRealm.ADMIN.token(), child, parent.username()).statusCode(201);
        GuardiansIT.linkGuardian(TestRealm.ADMIN.token(), sibling, parent.username()).statusCode(201);

        markFormer(TestRealm.ADMIN.token(), child)
                .statusCode(200)
                .body("guardians", empty());

        given()
                .auth().oauth2(parent.token())
                .get("/api/v1/profile")
                .then().statusCode(200)
                .body("lookedAfter.id", contains(sibling.toString()));
        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBER, child)
                .then().statusCode(200)
                .body("guardians", empty());
    }

    @Test
    void markingAMemberWhoIsAlreadyFormerIsAConflict() {
        final var id = register(newEmail(), CLUB_A);
        markFormer(TestRealm.ADMIN.token(), id).statusCode(200);

        markFormer(TestRealm.ADMIN.token(), id).statusCode(409);
    }

    @Test
    void anAnonymousCallerIsUnauthorizedAndTheMemberStaysActive() {
        final var id = register(newEmail(), CLUB_A);

        given().post(MEMBER + "/former", id).then().statusCode(401);

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .get(MEMBER, id)
                .then().statusCode(200)
                .body("status", equalTo("ACTIVE"));
    }

    @Test
    void markingAnUnknownMemberIsNotFound() {
        markFormer(TestRealm.ADMIN.token(), UUID.randomUUID()).statusCode(404);
    }
}
