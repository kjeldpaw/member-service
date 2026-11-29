package dk.wandywharang.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * Gives a Member without a login their own login: the email they will log in with.
 */
public record GiveLoginRequest(@NotBlank @Email String email) {
}
