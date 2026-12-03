package dk.wandyhwarang.it;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.Map;

/**
 * Runs a Mailpit container next to the integration tests' Postgres and Keycloak, so Keycloak can really send mail and
 * the tests can read it ({@link Mailpit}).
 *
 * <p>Keycloak's Dev Services container reaches Mailpit through the host: Mailpit's SMTP port is bound to the fixed host
 * port {@link #SMTP_HOST_PORT}, which {@code quarkus.keycloak.devservices.host-accessible-ports} exposes to the Keycloak
 * container as {@code host.testcontainers.internal}. The test realm's {@code smtpServer} points there. The three must
 * agree on the port.
 */
public class MailpitResource implements QuarkusTestResourceLifecycleManager {
    /**
     * The config property holding the base URL of Mailpit's HTTP API, as the tests reach it.
     */
    public static final String API_URL = "mailpit.api-url";
    static final int SMTP_HOST_PORT = 31025;
    private static final int SMTP_PORT = 1025;
    private static final int HTTP_PORT = 8025;

    private GenericContainer<?> mailpit;

    @Override
    public Map<String, String> start() {
        mailpit = new GenericContainer<>(DockerImageName.parse("axllent/mailpit:v1.34"))
                .withExposedPorts(HTTP_PORT)
                .waitingFor(Wait.forHttp("/livez").forPort(HTTP_PORT));
        mailpit.setPortBindings(List.of(SMTP_HOST_PORT + ":" + SMTP_PORT));
        mailpit.start();
        return Map.of(API_URL, "http://" + mailpit.getHost() + ":" + mailpit.getMappedPort(HTTP_PORT));
    }

    @Override
    public void stop() {
        if (mailpit != null) {
            mailpit.stop();
        }
    }
}
