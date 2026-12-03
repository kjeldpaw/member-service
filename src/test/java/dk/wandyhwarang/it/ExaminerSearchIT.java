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
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static dk.wandyhwarang.it.TestRealm.CLUB_A;
import static dk.wandyhwarang.it.TestRealm.CLUB_B;
import static dk.wandyhwarang.it.TestRealm.CLUB_C;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;

/**
 * Searching for Examiners by name, Members of all Clubs and External Examiners alike, over HTTP, against real
 * Postgres and Keycloak. See {@link MemberLifecycleIT} for how the integration tests run.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class ExaminerSearchIT {
    private static final String EXAMINERS = "/api/v1/examiners";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void instructorFindsExaminersInClubsTheyDoNotBelongToAndSeesOnlyTheirNames() throws SQLException {
        final var lastName = uniqueName();
        final var examiner = TestDatabase.insertNewMember(dataSource, "Hana", lastName, Set.of(CLUB_C));

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .queryParam("q", lastName)
                .get(EXAMINERS)
                .then().statusCode(200)
                .body("id", contains(examiner.toString()))
                .body("[0]", equalTo(member(examiner, "Hana", lastName)));
    }

    @Test
    void adminFindsExaminersInClubsTheyDoNotBelongTo() throws SQLException {
        final var lastName = uniqueName();
        final var examiner = TestDatabase.insertNewMember(dataSource, "Hana", lastName, Set.of(CLUB_C));

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .queryParam("q", lastName)
                .get(EXAMINERS)
                .then().statusCode(200)
                .body("[0]", equalTo(member(examiner, "Hana", lastName)))
                .body("id", contains(examiner.toString()));
    }

    @Test
    void adminFindsExaminersByFirstLastOrFullNameIgnoringCase()throws SQLException {
        final var lastName = uniqueName();
        final var inA = TestDatabase.insertNewMember(dataSource, "Hana", lastName, Set.of(CLUB_A));
        final var inBC = TestDatabase.insertNewMember(dataSource, "Jun", lastName, Set.of(CLUB_B, CLUB_C));
        final var adminToken = TestRealm.ADMIN.token();

        given()
                .auth().oauth2(adminToken)
                .queryParam("q", lastName.toUpperCase())
                .get(EXAMINERS)
                .then().statusCode(200)
                .body("id", containsInAnyOrder(inA.toString(), inBC.toString()));

        given()
                .auth().oauth2(adminToken)
                .queryParam("q", "jun " + lastName.substring(0, 10).toLowerCase())
                .get(EXAMINERS)
                .then().statusCode(200)
                .body("id", contains(inBC.toString()));
    }

    @Test
    void plainMemberIsForbiddenAndAnonymousCallerIsUnauthorised() {
        given()
                .auth().oauth2(TestRealm.MEMBER_A.token())
                .queryParam("q", "Test")
                .get(EXAMINERS)
                .then().statusCode(403);

        given()
                .queryParam("q", "Test")
                .get(EXAMINERS)
                .then().statusCode(401);
    }

    @Test
    void missingOrShorterThanTwoCharacterQueryIsABadRequest() {
        final var instructorToken = TestRealm.INSTRUCTOR_AB.token();

        given()
                .auth().oauth2(instructorToken)
                .get(EXAMINERS)
                .then().statusCode(400)
                .contentType("application/json")
                .body("message", equalTo("Query q must be at least 2 characters"));

        for (final var query : new String[]{"", "T", " T  "}) {
            given()
                    .auth().oauth2(instructorToken)
                    .queryParam("q", query)
                    .get(EXAMINERS)
                    .then().statusCode(400);
        }
    }

    @Test
    void resultsAreOrderedByNameAndCappedAtTwenty() throws SQLException {
        final var lastName = uniqueName();
        for (int i = 25; i >= 1; i--) {
            TestDatabase.insertNewMember(dataSource, String.format("Kim%02d", i), lastName, Set.of(CLUB_A));
        }
        final var firstTwenty = IntStream.rangeClosed(1, 20).mapToObj(i -> String.format("Kim%02d", i)).toArray();

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_C.token())
                .queryParam("q", lastName)
                .get(EXAMINERS)
                .then().statusCode(200)
                .body("firstName", contains(firstTwenty));
    }

    @Test
    void wildcardCharactersInTheQueryMatchOnlyThemselves() throws SQLException {
        final var lastName = uniqueName();
        final var underscored = TestDatabase.insertNewMember(dataSource, "Hana", lastName + "_x", Set.of(CLUB_A));
        TestDatabase.insertNewMember(dataSource, "Hana", lastName + "yx", Set.of(CLUB_A));
        final var instructorToken = TestRealm.INSTRUCTOR_AB.token();

        given()
                .auth().oauth2(instructorToken)
                .queryParam("q", "%%")
                .get(EXAMINERS)
                .then().statusCode(200)
                .body("$", empty());

        given()
                .auth().oauth2(instructorToken)
                .queryParam("q", lastName + "_x")
                .get(EXAMINERS)
                .then().statusCode(200)
                .body("id", contains(underscored.toString()));
    }

    @Test
    void findsMembersAndExternalExaminersTogetherSortedByNameAcrossBothKinds() throws SQLException {
        final var lastName = uniqueName();
        final var memberB = TestDatabase.insertNewMember(dataSource, "Sora", lastName + "B", Set.of(CLUB_C));
        final var externalA = createExternalExaminer("Min", lastName + "A", "Kukkiwon");
        final var memberA = TestDatabase.insertNewMember(dataSource, "Hana", lastName + "A", Set.of(CLUB_A));
        final var externalC = createExternalExaminer("Anna", lastName + "C", null);

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .queryParam("q", lastName)
                .get(EXAMINERS)
                .then().statusCode(200)
                .body("id", contains(memberA.toString(), externalA, memberB.toString(), externalC))
                .body("[0]", equalTo(member(memberA, "Hana", lastName + "A")))
                .body("[1]", equalTo(external(externalA, "Min", lastName + "A", "Kukkiwon")))
                .body("[3]", equalTo(external(externalC, "Anna", lastName + "C", null)));
    }

    @Test
    void externalExaminersAreFoundByFirstLastOrFullNameIgnoringCase() {
        final var lastName = uniqueName();
        final var external = createExternalExaminer("Hana", lastName, "Kukkiwon");
        final var adminToken = TestRealm.ADMIN.token();

        for (final var query : new String[]{lastName.toUpperCase(), "hana " + lastName.toLowerCase()}) {
            given()
                    .auth().oauth2(adminToken)
                    .queryParam("q", query)
                    .get(EXAMINERS)
                    .then().statusCode(200)
                    .body("id", contains(external));
        }
    }

    @Test
    void membersAndExternalExaminersTogetherAreCappedAtTwenty() throws SQLException {
        final var lastName = uniqueName();
        for (int i = 1; i <= 25; i += 2) {
            TestDatabase.insertNewMember(dataSource, String.format("Kim%02d", i), lastName, Set.of(CLUB_A));
        }
        for (int i = 2; i <= 24; i += 2) {
            createExternalExaminer(String.format("Kim%02d", i), lastName, null);
        }
        final var firstTwenty = IntStream.rangeClosed(1, 20).mapToObj(i -> String.format("Kim%02d", i)).toArray();

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .queryParam("q", lastName)
                .get(EXAMINERS)
                .then().statusCode(200)
                .body("firstName", contains(firstTwenty))
                .body("findAll { it.external }.size()", equalTo(10));
    }

    /**
     * Members and External Examiners are cut to twenty and ordered by the one same comparison of names: the
     * database's. The test database sorts linguistically (en_US.utf8), so Ø sorts as an O with an accent, before
     * "Ol", where a comparison of characters would put it after every O. Were each kind cut by one ordering and the
     * two merged by another, the External Examiner would be dropped.
     */
    @Test
    void membersAndExternalExaminersAreCutAndOrderedByTheSameComparisonOfNames() throws SQLException {
        final var name = uniqueName();
        for (int i = 1; i <= 20; i++) {
            TestDatabase.insertNewMember(dataSource, String.format("Kim%02d", i), name + "Olsen", Set.of(CLUB_A));
        }
        final var oeberg = createExternalExaminer("Hana", name + "\u00d8berg", null);
        final var firstNineteenOlsens = IntStream.rangeClosed(1, 19).mapToObj(i -> String.format("Kim%02d", i));
        final var expectedFirstNames = Stream.concat(Stream.of("Hana"), firstNineteenOlsens).toArray();

        given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .queryParam("q", name)
                .get(EXAMINERS)
                .then().statusCode(200)
                .body("[0].id", equalTo(oeberg))
                .body("firstName", contains(expectedFirstNames));
    }

    private static Map<String, Object> member(UUID id, String firstName, String lastName) {
        return examiner(id.toString(), firstName, lastName, false, null);
    }

    private static Map<String, Object> external(String id, String firstName, String lastName, String affiliation) {
        return examiner(id, firstName, lastName, true, affiliation);
    }

    private static Map<String, Object> examiner(String id, String firstName, String lastName, boolean external,
                                                String affiliation) {
        final var examiner = new HashMap<String, Object>();
        examiner.put("id", id);
        examiner.put("firstName", firstName);
        examiner.put("lastName", lastName);
        examiner.put("external", external);
        examiner.put("affiliation", affiliation);
        examiner.put("former", false);
        return examiner;
    }

    /**
     * Creates an External Examiner over the API as an Admin.
     *
     * @return their id
     */
    private static String createExternalExaminer(String firstName, String lastName, String affiliation) {
        final var body = new HashMap<String, Object>();
        body.put("firstName", firstName);
        body.put("lastName", lastName);
        body.put("affiliation", affiliation);
        return given()
                .auth().oauth2(TestRealm.ADMIN.token())
                .contentType("application/json").body(body)
                .post("/api/v1/external-examiners")
                .then().statusCode(201)
                .extract().path("id");
    }

    /**
     * A last name no other test uses, so a search for it finds only the Examiners a test inserts.
     */
    private static String uniqueName() {
        return "Examiner" + Long.toString(System.nanoTime(), 36);
    }
}
