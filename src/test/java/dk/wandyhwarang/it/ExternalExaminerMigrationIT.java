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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Migrates a database that already holds Members through changeset 1.8.0-external-examiners, and checks that it can
 * then hold External Examiners, with or without an affiliation, while the Members are untouched. Like
 * {@link LoginLinkMigrationIT}, the migration runs in a schema of its own.
 */
@QuarkusTest
@TestProfile(IntegrationTestProfile.class)
@Tag("integration")
class ExternalExaminerMigrationIT {
    private static final String CHANGELOG = "db/changelog/db.changelog-master.xml";
    /**
     * The changesets before the one that adds External Examiners.
     */
    private static final int BEFORE_EXTERNAL_EXAMINERS = 7;

    @Inject
    DataSource dataSource;

    @Test
    void anExistingDatabaseKeepsItsMembersAndCanHoldExternalExaminers() throws Exception {
        final var schema = "migration_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = dataSource.getConnection()) {
            execute(connection, "CREATE SCHEMA " + schema);
            execute(connection, "SET search_path TO " + schema);
            try {
                final var database = DatabaseFactory.getInstance()
                        .findCorrectDatabaseImplementation(new JdbcConnection(connection));
                database.setDefaultSchemaName(schema);
                final var liquibase = new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), database);

                liquibase.update(BEFORE_EXTERNAL_EXAMINERS, "");
                assertEquals(List.of(), strings(connection,
                        "SELECT table_name FROM information_schema.tables "
                                + "WHERE table_schema = current_schema() AND table_name = 'external_examiners'"));
                final var member = UUID.randomUUID();
                execute(connection, "INSERT INTO members (id, first_name, last_name) VALUES ('%s', 'Kim', 'Lee')"
                        .formatted(member));

                liquibase.update("");

                execute(connection, "INSERT INTO external_examiners (id, first_name, last_name, affiliation) "
                        + "VALUES ('%s', 'Hana', 'Park', 'Kukkiwon')".formatted(UUID.randomUUID()));
                execute(connection, "INSERT INTO external_examiners (id, first_name, last_name) "
                        + "VALUES ('%s', 'Hana', 'Park')".formatted(UUID.randomUUID()));
                assertEquals(List.of("Kukkiwon", "-"), strings(connection,
                        "SELECT coalesce(affiliation, '-') FROM external_examiners ORDER BY affiliation NULLS LAST"));
                assertEquals(List.of(member.toString()), strings(connection, "SELECT id::text FROM members"));
            } finally {
                execute(connection, "RESET search_path");
                execute(connection, "DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private static List<String> strings(Connection connection, String sql) throws SQLException {
        final var values = new ArrayList<String>();
        try (var statement = connection.prepareStatement(sql);
             var result = statement.executeQuery()) {
            while (result.next()) {
                values.add(result.getString(1));
            }
        }
        return values;
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
