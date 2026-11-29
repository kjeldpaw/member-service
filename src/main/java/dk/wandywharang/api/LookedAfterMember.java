package dk.wandywharang.api;

import jakarta.validation.constraints.NotEmpty;

import java.util.UUID;

/**
 * A Member the caller is Guardian of, as their Profile lists them.
 */
public record LookedAfterMember(@NotEmpty UUID id,
                                @NotEmpty String firstName,
                                @NotEmpty String lastName) {
}
