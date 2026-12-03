package dk.wandyhwarang.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;

import java.time.LocalDate;
import java.util.Optional;

/**
 * The changes to a Member. The email is their login, so a new one changes it in Keycloak too and must be verified
 * again. It is optional: without one, or with the one they have, it stays as it is. A Member without a login has none
 * to change; they are given a login instead.
 */
@Builder
public record UpdateMemberRequest(@NotEmpty String firstName, @NotEmpty String lastName, @NotNull Address address, Optional<String> phone, @Email String email, Optional<LocalDate> dateOfBirth) {
}
