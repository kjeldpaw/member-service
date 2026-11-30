package dk.wandyhwarang.api;

import java.util.UUID;

/**
 * A person outside Wandy Hwa Rang who can examine Graduations, with their affiliation, or null if unknown.
 */
public record ExternalExaminer(UUID id, String firstName, String lastName, String affiliation) {
}
