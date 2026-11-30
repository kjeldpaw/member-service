package dk.wandyhwarang.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;

import java.util.Optional;
import java.util.UUID;

/**
 * A Member who looks after another Member, as anyone who may see that Member sees them: only their name and how to
 * reach them (ADR 0005).
 */
public record Guardian(@NotEmpty UUID id,
                       @NotEmpty String firstName,
                       @NotEmpty String lastName,
                       Optional<@Email String> email,
                       Optional<String> phone) {
}
