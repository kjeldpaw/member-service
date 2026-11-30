package dk.wandyhwarang.repository;

import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finding people by name, as the Examiner lookup does for Members and External Examiners alike.
 */
final class NameSearch {
    /**
     * Matches a person whose first name, last name or full name, in lower case, is like the escaped pattern ?1.
     */
    static final String NAME_CONTAINS = Stream.of("firstName", "lastName", "concat(firstName, ' ', lastName)")
            .map(name -> "lower(" + name + ") like ?1 escape '\\'")
            .collect(Collectors.joining(" or "));

    private NameSearch() {
    }

    /**
     * The pattern for {@link #NAME_CONTAINS} that matches names containing the text, ignoring case, with LIKE's
     * wildcards escaped so they only match themselves.
     */
    static String containing(String text) {
        final var escaped = text.toLowerCase()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
