package dk.wandyhwarang.repository;

import io.quarkus.panache.common.Sort;

import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finding and ordering people, Members and External Examiners alike, by name.
 */
final class NameSearch {

    private NameSearch() {
    }

    /**
     * By last name, then first name, then id so the order is stable. A new Sort each time, as a Sort is mutable.
     */
    static Sort byName() {
        return Sort.by("lastName").and("firstName").and("id");
    }

    /**
     * The SQL condition that matches a row whose first name, last name or full name, in lower case, is like the
     * escaped pattern in the named parameter, made by {@link #containing}.
     */
    static String nameContains(String parameter) {
        return Stream.of("first_name", "last_name", "first_name || ' ' || last_name")
                .map(name -> "lower(" + name + ") like :" + parameter + " escape '\\'")
                .collect(Collectors.joining(" or "));
    }

    /**
     * The pattern for {@link #nameContains} that matches names containing the text, ignoring case, with LIKE's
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
