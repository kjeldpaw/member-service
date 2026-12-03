package dk.wandyhwarang.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Builder(toBuilder = true)
public record Member(@NotEmpty UUID id,
                     @NotEmpty String firstName,
                     @NotEmpty String lastName,
                     @NotNull MemberStatus status,
                     @NotNull Address address,
                     Optional<String> phone,
                     Optional<@Email String> email,
                     Optional<LocalDate> dateOfBirth,
                     @NotNull List<Club> clubs,
                     Optional<Graduation> graduation,
                     Set<Reference> references,
                     List<Guardian> guardians,
                     @JsonInclude(JsonInclude.Include.NON_ABSENT) Optional<Role> role,
                     @JsonInclude(JsonInclude.Include.NON_NULL) List<LookedAfterMember> lookedAfter,
                     @JsonInclude(JsonInclude.Include.NON_ABSENT) Optional<Boolean> setupEmailSent) {

    /**
     * Only an Admin sees a Member's Role, so it is left out unless the service adds it with {@link #withRole}. A Member
     * without a login has no email. Only the caller's own Profile lists the Members they look after, so that is left
     * out unless the service adds it with {@link #withLookedAfter}. Only the response to giving a Member a login says
     * whether their Setup Email was sent, so that is left out unless the service adds it with
     * {@link #withSetupEmailSent}.
     */
    public Member {
        if (email == null) {
            email = Optional.empty();
        }
        if (role == null) {
            role = Optional.empty();
        }
        if (guardians == null) {
            guardians = List.of();
        }
        if (setupEmailSent == null) {
            setupEmailSent = Optional.empty();
        }
    }

    public Member withRole(Role role) {
        return toBuilder().role(Optional.of(role)).build();
    }

    public Member withLookedAfter(List<LookedAfterMember> lookedAfter) {
        return toBuilder().lookedAfter(lookedAfter).build();
    }

    public Member withSetupEmailSent(boolean sent) {
        return toBuilder().setupEmailSent(Optional.of(sent)).build();
    }
}
