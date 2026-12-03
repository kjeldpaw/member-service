package dk.wandyhwarang.it;

import io.restassured.path.json.JsonPath;
import org.eclipse.microprofile.config.ConfigProvider;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Reads the emails that Keycloak sent to the Mailpit container that {@link MailpitResource} runs, through Mailpit's
 * HTTP API.
 */
public final class Mailpit {
    private static final Pattern ACTION_TOKEN_LINK = Pattern.compile("https?://\\S+/login-actions/action-token\\?\\S+");
    private static final Duration WAIT = Duration.ofSeconds(10);

    private Mailpit() {
    }

    /**
     * The latest Setup Email sent to this address, waiting a few seconds for it to arrive. Fails the test if none
     * arrives.
     */
    public static SetupEmail setupEmailTo(String email) {
        final var deadline = Instant.now().plus(WAIT);
        while (true) {
            final var setupEmail = latestSetupEmailTo(email);
            if (setupEmail.isPresent()) {
                return setupEmail.get();
            }
            if (Instant.now().isAfter(deadline)) {
                return fail("No Setup Email to " + email + " arrived in Mailpit within " + WAIT);
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return fail("Interrupted while waiting for the Setup Email to " + email);
            }
        }
    }

    /**
     * How many emails Mailpit has received for this address so far.
     */
    public static int emailCountTo(String email) {
        return messagesTo(email).size();
    }

    private static Optional<SetupEmail> latestSetupEmailTo(String email) {
        // Mailpit lists the newest message first
        for (final var message : messagesTo(email)) {
            final var id = (String) message.get("ID");
            final var text = given().get(apiUrl() + "/api/v1/message/{id}", id)
                    .then().statusCode(200)
                    .extract().jsonPath().getString("Text");
            final var link = ACTION_TOKEN_LINK.matcher(text);
            if (link.find()) {
                return Optional.of(new SetupEmail(email, (String) message.get("Subject"), URI.create(link.group())));
            }
        }
        return Optional.empty();
    }

    private static List<Map<String, Object>> messagesTo(String email) {
        final JsonPath result = given()
                .queryParam("query", "to:\"" + email + "\"")
                .get(apiUrl() + "/api/v1/search")
                .then().statusCode(200)
                .extract().jsonPath();
        return result.getList("messages");
    }

    private static String apiUrl() {
        return ConfigProvider.getConfig().getValue(MailpitResource.API_URL, String.class);
    }
}
