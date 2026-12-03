package dk.wandyhwarang.service;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.time.Duration;

/**
 * What every Setup Email carries. The client and redirect have no default, so the service won't start without them:
 * they decide where Keycloak's "Back to Application" link leads, which differs per environment.
 */
@ConfigMapping(prefix = "member-service.setup-email")
public interface SetupEmailConfig {

    /**
     * How long the email's link works.
     */
    @WithDefault("P7D")
    Duration lifespan();

    /**
     * The Keycloak client the email's link is issued for, sent as {@code client_id}.
     */
    String clientId();

    /**
     * Where Keycloak sends the user once the setup is done, sent as {@code redirect_uri}. Must match a redirect URI of
     * the client.
     */
    String redirectUri();
}
