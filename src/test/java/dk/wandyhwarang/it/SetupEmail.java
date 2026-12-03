package dk.wandyhwarang.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A Setup Email as Mailpit received it: who it went to, its subject and the link it carries to Keycloak's action
 * token endpoint.
 */
public record SetupEmail(String to, String subject, URI link) {

    /**
     * The action token the integration test profile configures: the frontend client, its redirect, and a week.
     */
    private static final ActionToken CONFIGURED = new ActionToken("wandyhwarang-frontend", "http://localhost:3000/",
            Duration.ofDays(7));

    /**
     * Asserts the link goes to Keycloak's action token endpoint and its token carries the configured client, redirect
     * and lifespan, so the person ends up back in the app.
     */
    public SetupEmail assertLinksBackToTheApp() {
        assertEquals("/realms/wandyhwarang/login-actions/action-token", link.getPath());
        assertEquals(CONFIGURED, actionToken());
        return this;
    }

    /**
     * The decoded value of the link's query parameter, such as {@code key}.
     */
    public Optional<String> queryParam(String name) {
        final var query = link.getRawQuery();
        if (query == null) {
            return Optional.empty();
        }
        return Arrays.stream(query.split("&"))
                .map(pair -> pair.split("=", 2))
                .filter(pair -> URLDecoder.decode(pair[0], StandardCharsets.UTF_8).equals(name))
                .map(pair -> pair.length == 2 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "")
                .findFirst();
    }

    /**
     * The action token the link carries as its {@code key}. Keycloak keeps the client and redirect the email was sent
     * with in this token, not in the link's own query.
     */
    public ActionToken actionToken() {
        final var token = queryParam("key").orElseThrow(() -> new IllegalStateException("The link carries no key"));
        final var payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
        try {
            final JsonNode claims = new ObjectMapper().readTree(payload);
            return new ActionToken(claims.path("azp").asText(null), claims.path("reduri").asText(null),
                    Duration.ofSeconds(claims.get("exp").asLong() - claims.get("iat").asLong()));
        } catch (IOException e) {
            throw new IllegalStateException("Could not parse the action token's claims", e);
        }
    }

    /**
     * What a Setup Email's action token says: the client it was issued for ({@code azp}), where Keycloak sends the user
     * once done ({@code reduri}), and how long it works from when it was issued.
     */
    public record ActionToken(String clientId, String redirectUri, Duration lifespan) {
    }
}
