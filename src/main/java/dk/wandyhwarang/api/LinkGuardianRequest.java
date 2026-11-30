package dk.wandyhwarang.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * Makes the Member with the email a Guardian of another Member.
 */
public record LinkGuardianRequest(@NotBlank @Email String email) {
}
