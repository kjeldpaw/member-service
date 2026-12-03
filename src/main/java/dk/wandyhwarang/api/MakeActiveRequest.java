package dk.wandyhwarang.api;

import jakarta.validation.constraints.Email;

/**
 * Makes a Former Member Active again: the email they will log in with, or none to make them Active without a login. A
 * blank email counts as none.
 */
public record MakeActiveRequest(@Email String email) {

    public MakeActiveRequest {
        if (email != null && email.isBlank()) {
            email = null;
        }
    }
}
