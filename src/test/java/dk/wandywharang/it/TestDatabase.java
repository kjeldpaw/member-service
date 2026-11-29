package dk.wandywharang.it;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * Seeds rows directly through the blocking JDBC datasource (the same one Liquibase uses). Club and belt have no
 * write endpoints, so this is the only way to set up reference data for the reactive member/graduation flows under
 * test.
 */
public final class TestDatabase {

    private TestDatabase() {
    }

    public static UUID insertClub(DataSource dataSource, String name) throws SQLException {
        final var id = UUID.randomUUID();
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "INSERT INTO clubs (id, name, street, city, zip_code) VALUES (?, ?, ?, ?, ?)")) {
            statement.setObject(1, id);
            statement.setString(2, name);
            statement.setString(3, "Main Street 1");
            statement.setString(4, "Aarhus");
            statement.setString(5, "8000");
            statement.executeUpdate();
        }
        return id;
    }

    public static UUID insertBelt(DataSource dataSource, String name, int rank) throws SQLException {
        final var id = UUID.randomUUID();
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "INSERT INTO belts (id, name, wait_time, rank) VALUES (?, ?, ?, ?)")) {
            statement.setObject(1, id);
            statement.setString(2, name);
            statement.setLong(3, 0L);
            statement.setInt(4, rank);
            statement.executeUpdate();
        }
        return id;
    }

    /**
     * Inserts the Club unless a Club with that id exists.
     */
    public static void ensureClub(DataSource dataSource, UUID id, String name) throws SQLException {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "INSERT INTO clubs (id, name) VALUES (?, ?) ON CONFLICT (id) DO NOTHING")) {
            statement.setObject(1, id);
            statement.setString(2, name);
            statement.executeUpdate();
        }
    }

    /**
     * Inserts a new Member with a random id and an email made from it, who belongs to the given Clubs.
     *
     * @return the new Member's id
     */
    public static UUID insertNewMember(DataSource dataSource, String firstName, String lastName, Set<UUID> clubIds)
            throws SQLException {
        final var id = UUID.randomUUID();
        ensureMember(dataSource, id, firstName, lastName, emailOf(id), clubIds);
        return id;
    }

    /**
     * Inserts a new Member with a random id, linked to the Keycloak user with the given id, as for a Member who got
     * their login after they were registered.
     *
     * @return the new Member's id, which is not their login
     */
    public static UUID insertMemberWithLogin(DataSource dataSource, UUID login, String email, Set<UUID> clubIds)
            throws SQLException {
        final var id = UUID.randomUUID();
        insertMember(dataSource, id, login, "Kim", "Lee", email, clubIds);
        return id;
    }

    /**
     * Inserts a new Member with a random id and an email made from it, without a login, such as a child looked after
     * by their Guardians.
     *
     * @return the new Member's id
     */
    public static UUID insertMemberWithoutLogin(DataSource dataSource, String firstName, String lastName,
                                                Set<UUID> clubIds) throws SQLException {
        final var id = UUID.randomUUID();
        insertMember(dataSource, id, null, firstName, lastName, emailOf(id), clubIds);
        return id;
    }

    public static void setDateOfBirth(DataSource dataSource, UUID memberId, LocalDate dateOfBirth) throws SQLException {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("UPDATE members SET date_of_birth = ? WHERE id = ?")) {
            statement.setObject(1, dateOfBirth);
            statement.setObject(2, memberId);
            statement.executeUpdate();
        }
    }

    /**
     * The email {@link #insertNewMember} gives the Member with that id.
     */
    public static String emailOf(UUID id) {
        return id + "@example.com";
    }

    /**
     * Inserts the Member unless a Member with that id exists, and links them to the given Clubs unless already
     * linked. Their login is their id, as for every Member registered before ADR 0004.
     */
    public static void ensureMember(DataSource dataSource, UUID id, String firstName, String lastName, String email,
                                    Set<UUID> clubIds) throws SQLException {
        insertMember(dataSource, id, id, firstName, lastName, email, clubIds);
    }

    private static void insertMember(DataSource dataSource, UUID id, UUID login, String firstName, String lastName,
                                     String email, Set<UUID> clubIds) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            try (var statement = connection.prepareStatement(
                    "INSERT INTO members (id, keycloak_user_id, first_name, last_name, email) VALUES (?, ?, ?, ?, ?) "
                            + "ON CONFLICT (id) DO NOTHING")) {
                statement.setObject(1, id);
                statement.setObject(2, login);
                statement.setString(3, firstName);
                statement.setString(4, lastName);
                statement.setString(5, email);
                statement.executeUpdate();
            }
            for (final var clubId : clubIds) {
                try (var statement = connection.prepareStatement(
                        "INSERT INTO members_clubs (member_id, club_id) VALUES (?, ?) ON CONFLICT DO NOTHING")) {
                    statement.setObject(1, id);
                    statement.setObject(2, clubId);
                    statement.executeUpdate();
                }
            }
        }
    }
}
