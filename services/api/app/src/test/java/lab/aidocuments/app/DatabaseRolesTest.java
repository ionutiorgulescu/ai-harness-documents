package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Least privilege in the database (ADRs 0014 and 0015), checked against the real setup scripts and
 * migrations: the app's role reads and writes rows but can't change the schema, and the app and
 * Keycloak can't reach each other's database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class DatabaseRolesTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry); // starting the app applies the migrations
    }

    @Test
    void the_app_reads_and_writes_rows_in_tables_the_migrations_create() throws SQLException {
        // A table created by the owner, as a migration would.
        try (Connection owner = TestDatabase.asOwner();
                Statement statement = owner.createStatement()) {
            statement.execute("CREATE TABLE role_check (id bigint GENERATED ALWAYS AS IDENTITY, note text)");
        }

        try (Connection app = TestDatabase.asApp("documents");
                Statement statement = app.createStatement()) {
            statement.execute("INSERT INTO role_check (note) VALUES ('written by the app')");
            try (ResultSet rows = statement.executeQuery("SELECT note FROM role_check")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("note")).isEqualTo("written by the app");
            }
            statement.execute("DELETE FROM role_check");
        } finally {
            try (Connection owner = TestDatabase.asOwner();
                    Statement statement = owner.createStatement()) {
                statement.execute("DROP TABLE role_check");
            }
        }
    }

    @Test
    void the_app_cannot_change_the_schema() throws SQLException {
        try (Connection app = TestDatabase.asApp("documents");
                Statement statement = app.createStatement()) {
            assertThatThrownBy(() -> statement.execute("CREATE TABLE sneaky (id int)"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("permission denied");
            assertThatThrownBy(() -> statement.execute("DROP TABLE flyway_schema_history"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("must be owner");
        }
    }

    @Test
    void the_app_may_change_an_applications_status_and_nothing_else_of_it() throws SQLException {
        try (Connection app = TestDatabase.asApp("documents");
                Statement statement = app.createStatement()) {
            // No row needs to match: Postgres checks the privilege before looking for rows.
            statement.execute("UPDATE applications SET status = 'reading' WHERE false");
            assertThatThrownBy(() -> statement.execute("UPDATE applications SET form_values = '{}' WHERE false"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("permission denied");
            assertThatThrownBy(() -> statement.execute("DELETE FROM applications WHERE false"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("permission denied");
        }
    }

    @Test
    void readings_are_written_once_and_never_changed() throws SQLException {
        try (Connection app = TestDatabase.asApp("documents");
                Statement statement = app.createStatement()) {
            assertThatThrownBy(() -> statement.execute("UPDATE readings SET pages = 1 WHERE false"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("permission denied");
            assertThatThrownBy(() -> statement.execute("DELETE FROM readings WHERE false"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("permission denied");
        }
    }

    @Test
    void decisions_and_their_audit_steps_are_written_once_and_never_changed() throws SQLException {
        try (Connection app = TestDatabase.asApp("documents");
                Statement statement = app.createStatement()) {
            for (String change : List.of(
                    "UPDATE decisions SET outcome = 'accepted' WHERE false",
                    "DELETE FROM decisions WHERE false",
                    "UPDATE audit_steps SET result = 'passed' WHERE false",
                    "DELETE FROM audit_steps WHERE false")) {
                assertThatThrownBy(() -> statement.execute(change))
                        .as(change)
                        .isInstanceOf(SQLException.class)
                        .hasMessageContaining("permission denied");
            }
        }
    }

    @Test
    void reviews_and_the_access_log_are_written_once_and_never_changed() throws SQLException {
        try (Connection app = TestDatabase.asApp("documents");
                Statement statement = app.createStatement()) {
            for (String change : List.of(
                    "UPDATE reviews SET decision = 'approve' WHERE false",
                    "DELETE FROM reviews WHERE false",
                    "UPDATE access_log SET action = 'approved' WHERE false",
                    "DELETE FROM access_log WHERE false")) {
                assertThatThrownBy(() -> statement.execute(change))
                        .as(change)
                        .isInstanceOf(SQLException.class)
                        .hasMessageContaining("permission denied");
            }
        }
    }

    @Test
    void the_app_cannot_reach_keycloaks_database() {
        assertThatThrownBy(() -> TestDatabase.asApp("keycloak").close())
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("permission denied");
    }

    @Test
    void keycloak_cannot_reach_the_apps_database() {
        assertThatThrownBy(() -> TestDatabase.asKeycloak("documents").close())
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("permission denied");
    }
}
