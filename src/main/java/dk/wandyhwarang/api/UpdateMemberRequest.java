package dk.wandyhwarang.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;

import java.time.LocalDate;
import java.util.Optional;

/**
 * The changes to a Member. For an Active Member the email is their login, so a new one changes it in Keycloak too and
 * must be verified again. It is optional: without one, or with the one they have, it stays as it is. An Active Member
 * without a login has none to change; they are given a login instead. A Former Member's email is only a contact
 * address, so it is set as it is, and no email, or a blank one, clears it (ADR 0007).
 */
@Builder
public record UpdateMemberRequest(@NotEmpty String firstName, @NotEmpty String lastName, @NotNull Address address, Optional<String> phone, @Email String email, Optional<LocalDate> dateOfBirth) {
}
