package dk.wandyhwarang.it;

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
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Migrates a database whose Members have no status yet through changeset 1.11.0-member-status, and checks that every
 * existing Member, with or without a login, is Active, and that the database then refuses a Former Member with a
 * login (ADR 0007). Like {@link LoginLinkMigrationIT}, the migration runs in a schema of its own.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class MemberStatusMigrationIT {
    private static final String CHANGELOG = "db/changelog/db.changelog-master.xml";
    /**
     * The changesets before the one that adds the status.
     */
    private static final int BEFORE_STATUS = 9;

    @Inject
    DataSource dataSource;

    @Test
    void existingMembersAreActiveAndAFormerMemberCannotHaveALogin() throws Exception {
        final var schema = "migration_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = dataSource.getConnection()) {
            execute(connection, "CREATE SCHEMA " + schema);
            execute(connection, "SET search_path TO " + schema);
            try {
                final var database = DatabaseFactory.getInstance()
                        .findCorrectDatabaseImplementation(new JdbcConnection(connection));
                database.setDefaultSchemaName(schema);
                final var liquibase = new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), database);

                liquibase.update(BEFORE_STATUS, "");
                final var withLogin = UUID.randomUUID();
                execute(connection, ("INSERT INTO members (id, keycloak_user_id, first_name, last_name, email) "
                        + "VALUES ('%s', '%1$s', 'Kim', 'Lee', '%1$s@example.com')").formatted(withLogin));
                final var withoutLogin = UUID.randomUUID();
                execute(connection, "INSERT INTO members (id, first_name, last_name) VALUES ('%s', 'Sam', 'Lee')"
                        .formatted(withoutLogin));

                liquibase.update("");
                // A refused statement must not abort the transaction the clean-up below runs in
                connection.setAutoCommit(true);

                assertEquals(Map.of(withLogin, "ACTIVE", withoutLogin, "ACTIVE"), statuses(connection));
                final var former = UUID.randomUUID();
                execute(connection, "INSERT INTO members (id, first_name, last_name, email, status) "
                        + "VALUES ('%s', 'Lee', 'Park', 'former-%1$s@example.com', 'FORMER')".formatted(former));
                assertThrows(SQLException.class, () -> execute(connection,
                        "UPDATE members SET keycloak_user_id = id WHERE id = '%s'".formatted(former)));
            } finally {
                execute(connection, "RESET search_path");
                execute(connection, "DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private static Map<UUID, String> statuses(Connection connection) throws SQLException {
        final var statuses = new HashMap<UUID, String>();
        try (var statement = connection.prepareStatement("SELECT id, status FROM members");
             var result = statement.executeQuery()) {
            while (result.next()) {
                statuses.put(result.getObject(1, UUID.class), result.getString(2));
            }
        }
        return statuses;
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
