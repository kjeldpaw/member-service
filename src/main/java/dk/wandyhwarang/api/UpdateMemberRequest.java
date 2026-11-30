package dk.wandyhwarang.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;

import java.time.LocalDate;
import java.util.Optional;

/**
 * The changes to a Member. The email is optional and not changed: it is the Member's login, and a Member without a
 * login has none.
 */
@Builder
public record UpdateMemberRequest(@NotEmpty String firstName, @NotEmpty String lastName, @NotNull Address address, Optional<String> phone, @Email String email, Optional<LocalDate> dateOfBirth) {
}
