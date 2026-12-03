package dk.wandyhwarang.it;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.time.Duration;

import static dk.wandyhwarang.it.TestRealm.CLUB_A;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Setup Email that Keycloak sends a Member who is given a login, as it arrives in Mailpit.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class SetupEmailIT {

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() throws SQLException {
        TestRealm.seed(dataSource);
    }

    @Test
    void aMemberCreatedWithALoginReceivesTheSetupEmail() {
        final var email = MemberRequests.newEmail();

        MemberRequests.register(email, CLUB_A);

        final var setupEmail = Mailpit.setupEmailTo(email);
        assertEquals("/realms/wandyhwarang/login-actions/action-token", setupEmail.link().getPath());
        assertTrue(setupEmail.queryParam("key").isPresent());
    }

    @Test
    void theSetupEmailLinksBackToTheAppAndLastsTheConfiguredLifespan() {
        final var email = MemberRequests.newEmail();

        MemberRequests.register(email, CLUB_A);

        final var token = Mailpit.setupEmailTo(email).actionToken();
        assertEquals(new SetupEmail.ActionToken("wandyhwarang-frontend", "http://localhost:3000/", Duration.ofDays(7)),
                token);
    }
}
