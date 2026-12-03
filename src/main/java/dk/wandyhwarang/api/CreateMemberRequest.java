package dk.wandyhwarang.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A new Member, Active unless the status says Former. An Active Member's email is their login; without one, such as
 * for a child, the Member gets no login and no Role. A Former Member never gets a login, so their email, if any, is
 * only an address to reach them by (ADR 0007). A blank email counts as none. The Role is optional and defaults to
 * {@link Role#MEMBER}; only an Admin may ask for a higher one, and only for a Member who gets a login.
 */
@Builder
public record CreateMemberRequest(@NotEmpty String firstName, @NotEmpty String lastName, @NotNull Address address, Optional<String> phone, @Email String email, Optional<LocalDate> dateOfBirth, @NotEmpty Set<@NotNull UUID> clubIds, Role role, MemberStatus status) {

    public CreateMemberRequest {
        if (email != null && email.isBlank()) {
            email = null;
        }
        if (role == null) {
            role = Role.MEMBER;
        }
        if (status == null) {
            status = MemberStatus.ACTIVE;
        }
    }

    /**
     * Whether the new Member gets a login, which an Active Member with an email does.
     */
    public boolean hasLogin() {
        return email != null && status == MemberStatus.ACTIVE;
    }
}
