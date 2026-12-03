package dk.wandyhwarang.service;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Setup Email settings as the service reads them at startup.
 */
class SetupEmailConfigTest {
    private static final String CLIENT_ID = "member-service.setup-email.client-id";
    private static final String REDIRECT_URI = "member-service.setup-email.redirect-uri";

    private static SetupEmailConfig read(Map<String, String> properties) {
        final SmallRyeConfig config = new SmallRyeConfigBuilder()
                .withMapping(SetupEmailConfig.class)
                .withSources(new PropertiesConfigSource(properties, "test", 100))
                .build();
        return config.getConfigMapping(SetupEmailConfig.class);
    }

    @Test
    void theLinkLastsSevenDaysByDefault() {
        final var setupEmail = read(Map.of(CLIENT_ID, "wandyhwarang-frontend", REDIRECT_URI, "https://wandyhwarang.dk/"));

        assertEquals(Duration.ofDays(7), setupEmail.lifespan());
        assertEquals("wandyhwarang-frontend", setupEmail.clientId());
        assertEquals("https://wandyhwarang.dk/", setupEmail.redirectUri());
    }

    @Test
    void theLifespanCanBeConfigured() {
        final var setupEmail = read(Map.of(CLIENT_ID, "c", REDIRECT_URI, "https://example.com/",
                "member-service.setup-email.lifespan", "P2D"));

        assertEquals(Duration.ofDays(2), setupEmail.lifespan());
    }

    @Test
    void theServiceWontStartWithoutTheClient() {
        final var failure = assertThrows(RuntimeException.class, () -> read(Map.of(REDIRECT_URI, "https://wandyhwarang.dk/")));

        assertTrue(failure.getMessage().contains(CLIENT_ID), failure.getMessage());
    }

    @Test
    void theServiceWontStartWithoutTheRedirect() {
        final var failure = assertThrows(RuntimeException.class, () -> read(Map.of(CLIENT_ID, "wandyhwarang-frontend")));

        assertTrue(failure.getMessage().contains(REDIRECT_URI), failure.getMessage());
    }
}
