package dk.wandywharang.it;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Migrates a database whose Members have no login link yet through changeset 1.6.0-keycloak-user-id, and checks that
 * every Member keeps their id and is linked to the Keycloak user with that id (ADR 0004). Like
 * {@link MemberClubMigrationIT}, the migration runs in a schema of its own.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class LoginLinkMigrationIT {
    private static final String CHANGELOG = "db/changelog/db.changelog-master.xml";
    /**
     * The changesets before the one that adds the login link.
     */
    private static final int BEFORE_LOGIN_LINK = 4;

    @Inject
    DataSource dataSource;

    @Test
    void existingMembersKeepTheirIdAndAreLinkedToTheKeycloakUserWithThatId() throws Exception {
        final var schema = "migration_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = dataSource.getConnection()) {
            execute(connection, "CREATE SCHEMA " + schema);
            execute(connection, "SET search_path TO " + schema);
            try {
                final var database = DatabaseFactory.getInstance()
                        .findCorrectDatabaseImplementation(new JdbcConnection(connection));
                database.setDefaultSchemaName(schema);
                final var liquibase = new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), database);

                liquibase.update(BEFORE_LOGIN_LINK, "");
                final var kim = insertMember(connection);
                final var sam = insertMember(connection);

                liquibase.update("");

                assertEquals(Map.of(kim, kim, sam, sam), loginLinks(connection));
            } finally {
                execute(connection, "RESET search_path");
                execute(connection, "DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private static UUID insertMember(Connection connection) throws SQLException {
        final var id = UUID.randomUUID();
        try (var statement = connection.prepareStatement(
                "INSERT INTO members (id, first_name, last_name, email) VALUES (?, ?, ?, ?)")) {
            statement.setObject(1, id);
            statement.setString(2, "Kim");
            statement.setString(3, "Lee");
            statement.setString(4, id + "@example.com");
            statement.executeUpdate();
        }
        return id;
    }

    private static Map<UUID, UUID> loginLinks(Connection connection) throws SQLException {
        final var links = new HashMap<UUID, UUID>();
        try (var statement = connection.prepareStatement("SELECT id, keycloak_user_id FROM members");
             var result = statement.executeQuery()) {
            while (result.next()) {
                links.put(result.getObject(1, UUID.class), result.getObject(2, UUID.class));
            }
        }
        return links;
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
