package dk.wandywharang.it;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Set;

import static dk.wandywharang.it.TestRealm.CLUB_A;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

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
}
