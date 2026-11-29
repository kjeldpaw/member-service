package dk.wandywharang.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A new Member. The email is their login; without one, such as for a child, the Member gets no login and no Role. A
 * blank email counts as none. The Role is optional and defaults to {@link Role#MEMBER}; only an Admin may ask for a
 * higher one.
 */
@Builder
public record CreateMemberRequest(@NotEmpty String firstName, @NotEmpty String lastName, @NotNull Address address, Optional<String> phone, @Email String email, Optional<LocalDate> dateOfBirth, @NotEmpty Set<@NotNull UUID> clubIds, Role role) {

    public CreateMemberRequest {
        if (email != null && email.isBlank()) {
            email = null;
        }
        if (role == null) {
            role = Role.MEMBER;
        }
    }

    /**
     * Whether the new Member gets a login, which they do when they have an email.
     */
    public boolean hasLogin() {
        return email != null;
    }
}
