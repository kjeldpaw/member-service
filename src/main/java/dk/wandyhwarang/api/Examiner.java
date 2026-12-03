package dk.wandyhwarang.api;

import jakarta.validation.constraints.NotEmpty;

import java.util.UUID;

/**
 * A Member or External Examiner who examined a Graduation, or who can.
 *
 * @param external    whether they are an External Examiner rather than a Member
 * @param affiliation where an External Examiner comes from, or null if unknown; always null for a Member
 * @param former      whether they are a Former Member; always false for an Active Member or External Examiner
 */
public record Examiner(@NotEmpty UUID id,
                       @NotEmpty String firstName,
                       @NotEmpty String lastName,
                       boolean external,
                       String affiliation,
                       boolean former) {
}
