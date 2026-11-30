package dk.wandyhwarang.api;

import jakarta.validation.constraints.NotBlank;

/**
 * A new External Examiner, or the corrections to one. The affiliation is optional; a blank one counts as none.
 */
public record ExternalExaminerRequest(@NotBlank String firstName, @NotBlank String lastName, String affiliation) {

    public ExternalExaminerRequest {
        if (affiliation != null && affiliation.isBlank()) {
            affiliation = null;
        }
    }
}
