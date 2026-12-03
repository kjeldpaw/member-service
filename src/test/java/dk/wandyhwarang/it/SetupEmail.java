package dk.wandyhwarang.it;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

/**
 * A Setup Email as Mailpit received it: who it went to, its subject and the link it carries to Keycloak's action
 * token endpoint.
 */
public record SetupEmail(String to, String subject, URI link) {

    /**
     * The decoded value of the link's query parameter, such as {@code key}, {@code client_id} or {@code redirect_uri}.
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
}
