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
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

/**
 * Graduations examined by Members and External Examiners together (ADR 0006), over HTTP against real Postgres and
 * Keycloak. See {@link MemberLifecycleIT} for how the integration tests run.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class GraduationExaminersIT {
    private static final String EXTERNAL_EXAMINERS = "/api/v1/external-examiners";
    private static final String GRADUATION = "/api/v1/members/{id}/graduation";

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void instructorCreatesAGraduationExaminedByAMemberAndAnExternalExaminer() throws SQLException {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();
        final var graduate = TestDatabase.insertNewMember(dataSource, "Sam", lastName, Set.of(CLUB_A));
        final var member = TestDatabase.insertNewMember(dataSource, "Jun", lastName, Set.of(CLUB_C));
        final var external = createExternalExaminer(adminToken, "Hana", lastName, "Kukkiwon");
        final var belt = TestDatabase.insertBelt(dataSource, "Test Belt " + UUID.randomUUID(), 100);

        given()
                .auth().oauth2(TestRealm.INSTRUCTOR_AB.token())
                .contentType("application/json")
                .body(Map.of("date", "2026-06-01", "graduatedBy", Set.of(member, external), "beltId", belt))
                .post(GRADUATION, graduate)
                .then().statusCode(201)
                .body("graduation.graduatedBy", containsInAnyOrder(
                        examiner(member, "Jun", lastName, false, null),
                        examiner(external, "Hana", lastName, true, "Kukkiwon")));
    }

    @Test
    void adminUpdatesAGraduationToAnotherMixOfExaminers() throws SQLException {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();
        final var graduate = TestDatabase.insertNewMember(dataSource, "Sam", lastName, Set.of(CLUB_A));
        final var member = TestDatabase.insertNewMember(dataSource, "Jun", lastName, Set.of(CLUB_C));
        final var first = createExternalExaminer(adminToken, "Hana", lastName, "Kukkiwon");
        final var second = createExternalExaminer(adminToken, "Min", lastName, null);
        final var belt = TestDatabase.insertBelt(dataSource, "Test Belt " + UUID.randomUUID(), 100);
        final var graduation = createGraduation(adminToken, graduate, belt, Set.of(member, first));

        given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(Map.of("date", "2026-07-01", "graduatedBy", Set.of(first, second), "beltId", belt))
                .put(GRADUATION + "/{graduationId}", graduate, graduation)
                .then().statusCode(200)
                .body("graduation.graduatedBy", containsInAnyOrder(
                        examiner(first, "Hana", lastName, true, "Kukkiwon"),
                        examiner(second, "Min", lastName, true, null)));

        given()
                .auth().oauth2(adminToken)
                .get("/api/v1/members/{id}", graduate)
                .then().statusCode(200)
                .body("graduation.graduatedBy.id", containsInAnyOrder(first, second));
    }

    @Test
    void aRenamedExternalExaminerShowsWithTheNewNameOnTheirGraduations() throws SQLException {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();
        final var graduate = TestDatabase.insertNewMember(dataSource, "Sam", lastName, Set.of(CLUB_A));
        final var external = createExternalExaminer(adminToken, "Hanna", lastName, "Kukiwon");
        final var belt = TestDatabase.insertBelt(dataSource, "Test Belt " + UUID.randomUUID(), 100);
        createGraduation(adminToken, graduate, belt, Set.of(external));

        given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(Map.of("firstName", "Hana", "lastName", lastName, "affiliation", "Kukkiwon"))
                .put(EXTERNAL_EXAMINERS + "/{id}", external)
                .then().statusCode(200);

        given()
                .auth().oauth2(adminToken)
                .get("/api/v1/members/{id}", graduate)
                .then().statusCode(200)
                .body("graduation.graduatedBy", contains(examiner(external, "Hana", lastName, true, "Kukkiwon")));
    }

    @Test
    void anIdThatIsNeitherAMemberNorAnExternalExaminerIsABadRequest() throws SQLException {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();
        final var graduate = TestDatabase.insertNewMember(dataSource, "Sam", lastName, Set.of(CLUB_A));
        final var external = createExternalExaminer(adminToken, "Hana", lastName, "Kukkiwon");
        final var belt = TestDatabase.insertBelt(dataSource, "Test Belt " + UUID.randomUUID(), 100);
        final var unknown = UUID.randomUUID().toString();

        given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(Map.of("date", "2026-06-01", "graduatedBy", Set.of(external, unknown), "beltId", belt))
                .post(GRADUATION, graduate)
                .then().statusCode(400);

        final var graduation = createGraduation(adminToken, graduate, belt, Set.of(external));
        given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(Map.of("date", "2026-07-01", "graduatedBy", Set.of(unknown), "beltId", belt))
                .put(GRADUATION + "/{graduationId}", graduate, graduation)
                .then().statusCode(400);

        given()
                .auth().oauth2(adminToken)
                .get("/api/v1/members/{id}", graduate)
                .then().statusCode(200)
                .body("graduation.id", equalTo(graduation))
                .body("graduation.previousGraduation", nullValue())
                .body("graduation.date", equalTo("2026-06-01"))
                .body("graduation.graduatedBy.id", contains(external));
    }

    @Test
    void anExternalExaminerOnAGraduationCannotBeDeletedUntilTheyAreRemovedFromIt() throws SQLException {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();
        final var graduate = TestDatabase.insertNewMember(dataSource, "Sam", lastName, Set.of(CLUB_A));
        final var member = TestDatabase.insertNewMember(dataSource, "Jun", lastName, Set.of(CLUB_C));
        final var external = createExternalExaminer(adminToken, "Hana", lastName, "Kukkiwon");
        final var belt = TestDatabase.insertBelt(dataSource, "Test Belt " + UUID.randomUUID(), 100);
        final var graduation = createGraduation(adminToken, graduate, belt, Set.of(member, external));

        given()
                .auth().oauth2(adminToken)
                .delete(EXTERNAL_EXAMINERS + "/{id}", external)
                .then().statusCode(409)
                .contentType("application/json")
                .body("message", equalTo("External Examiner is an Examiner on a Graduation"));

        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS + "/{id}", external)
                .then().statusCode(200);
        given()
                .auth().oauth2(adminToken)
                .get("/api/v1/members/{id}", graduate)
                .then().statusCode(200)
                .body("graduation.graduatedBy.id", containsInAnyOrder(member.toString(), external));

        given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(Map.of("date", "2026-06-01", "graduatedBy", Set.of(member), "beltId", belt))
                .put(GRADUATION + "/{graduationId}", graduate, graduation)
                .then().statusCode(200);

        given()
                .auth().oauth2(adminToken)
                .delete(EXTERNAL_EXAMINERS + "/{id}", external)
                .then().statusCode(204);
        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS + "/{id}", external)
                .then().statusCode(404);
    }

    /**
     * The check that an External Examiner is no Examiner and their deletion are two statements, so a Graduation can
     * gain them as an Examiner in between. A trigger stands in for that other request: it links them to a Graduation
     * just before the row is deleted, so the database's foreign key refuses the deletion.
     */
    @Test
    void anExternalExaminerWhoBecomesAnExaminerWhileBeingDeletedIsAConflictAndIsKept() throws SQLException {
        final var adminToken = TestRealm.ADMIN.token();
        final var lastName = uniqueName();
        final var graduate = TestDatabase.insertNewMember(dataSource, "Sam", lastName, Set.of(CLUB_A));
        final var member = TestDatabase.insertNewMember(dataSource, "Jun", lastName, Set.of(CLUB_C));
        final var external = createExternalExaminer(adminToken, "Hana", lastName, "Kukkiwon");
        final var belt = TestDatabase.insertBelt(dataSource, "Test Belt " + UUID.randomUUID(), 100);
        final var graduation = createGraduation(adminToken, graduate, belt, Set.of(member));
        final var trigger = "link_" + external.replace("-", "");

        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE FUNCTION %1$s() RETURNS trigger AS $$
                    BEGIN
                        INSERT INTO graduation_external_examiners (graduation_id, external_examiner_id)
                        VALUES ('%2$s', OLD.id);
                        RETURN OLD;
                    END $$ LANGUAGE plpgsql""".formatted(trigger, graduation));
            statement.execute("""
                    CREATE TRIGGER %1$s BEFORE DELETE ON external_examiners FOR EACH ROW
                    WHEN (OLD.id = '%2$s') EXECUTE FUNCTION %1$s()""".formatted(trigger, external));
        }
        try {
            given()
                    .auth().oauth2(adminToken)
                    .delete(EXTERNAL_EXAMINERS + "/{id}", external)
                    .then().statusCode(409)
                    .contentType("application/json")
                    .body("message", equalTo("External Examiner is an Examiner on a Graduation"));
        } finally {
            try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
                statement.execute("DROP TRIGGER %1$s ON external_examiners".formatted(trigger));
                statement.execute("DROP FUNCTION %1$s()".formatted(trigger));
            }
        }

        given()
                .auth().oauth2(adminToken)
                .get(EXTERNAL_EXAMINERS + "/{id}", external)
                .then().statusCode(200);
    }

    /**
     * Creates a Graduation for the Member over the API as an Admin.
     *
     * @return its id
     */
    private static String createGraduation(String adminToken, Object memberId, Object beltId, Set<Object> examiners) {
        return given()
                .auth().oauth2(adminToken)
                .contentType("application/json")
                .body(Map.of("date", "2026-06-01", "graduatedBy", examiners, "beltId", beltId))
                .post(GRADUATION, memberId)
                .then().statusCode(201)
                .extract().path("graduation.id");
    }

    /**
     * An Active Member or External Examiner as a Graduation or the Examiner lookup shows them.
     */
    private static Map<String, Object> examiner(Object id, String firstName, String lastName, boolean external,
                                                String affiliation) {
        final var examiner = new HashMap<String, Object>();
        examiner.put("id", id.toString());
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
    private static String createExternalExaminer(String adminToken, String firstName, String lastName,
                                                 String affiliation) {
        final var body = new HashMap<String, Object>();
        body.put("firstName", firstName);
        body.put("lastName", lastName);
        body.put("affiliation", affiliation);
        return given()
                .auth().oauth2(adminToken)
                .contentType("application/json").body(body)
                .post(EXTERNAL_EXAMINERS)
                .then().statusCode(201)
                .extract().path("id");
    }

    /**
     * A last name no other test uses, so a search for it finds only the Examiners a test creates.
     */
    private static String uniqueName() {
        return "Graduation" + Long.toString(System.nanoTime(), 36);
    }
}
