package lab.aidocuments.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * One real Postgres for the whole test run, in Docker (Testcontainers): the same image and the
 * same setup scripts (infra/postgres/init) as infra/docker-compose.yml, so the tests see the same
 * roles. Started on first use; Testcontainers removes it when the JVM exits.
 */
public final class TestDatabase {

    static final String OWNER = "documents";
    static final String APP_USER = "documents_app";
    static final String APP_PASSWORD = "app-test-password";
    static final String KEYCLOAK_PASSWORD = "keycloak-test-password";

    // Started once, shared by every test; Testcontainers stops it when the run ends.
    @SuppressWarnings("resource")
    private static final PostgreSQLContainer POSTGRES =
            withInitScripts(new PostgreSQLContainer(ComposeImages.of("postgres"))
                    .withDatabaseName(OWNER)
                    .withUsername(OWNER)
                    .withPassword("owner-test-password")
                    .withEnv("APP_DB_USER", APP_USER)
                    .withEnv("APP_DB_PASSWORD", APP_PASSWORD)
                    .withEnv("KEYCLOAK_DB_PASSWORD", KEYCLOAK_PASSWORD));

    private TestDatabase() {}

    private static PostgreSQLContainer withInitScripts(PostgreSQLContainer container) {
        Path dir = Path.of(System.getProperty("documents.postgres-init", "../../../infra/postgres/init"));
        try (var scripts = Files.list(dir)) {
            scripts.filter(script -> script.toString().endsWith(".sh"))
                    .forEach(script -> container.withCopyFileToContainer(
                            MountableFile.forHostPath(script), // keeps the file's own permissions, as Compose does
                            "/docker-entrypoint-initdb.d/" + script.getFileName()));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Can't read the Postgres init scripts in " + dir, e);
        }
        return container;
    }

    private static PostgreSQLContainer started() {
        synchronized (POSTGRES) {
            if (!POSTGRES.isRunning()) {
                POSTGRES.start();
            }
        }
        return POSTGRES;
    }

    /**
     * For {@code @DynamicPropertySource}: the app connects as its own limited role, Flyway as the
     * owner, as in application.yaml.
     */
    public static void register(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> started().getJdbcUrl());
        registry.add("spring.datasource.username", () -> APP_USER);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);
        registry.add("spring.flyway.user", () -> started().getUsername());
        registry.add("spring.flyway.password", () -> started().getPassword());
        registry.add("spring.flyway.placeholders.appRole", () -> APP_USER);
    }

    /** A connection as the schema owner (the role migrations run as). */
    public static Connection asOwner() throws SQLException {
        return connect("documents", started().getUsername(), started().getPassword());
    }

    /** A connection as the app's limited role, to the given database. */
    public static Connection asApp(String database) throws SQLException {
        return connect(database, APP_USER, APP_PASSWORD);
    }

    /** A connection as Keycloak's role, to the given database. */
    public static Connection asKeycloak(String database) throws SQLException {
        return connect(database, "keycloak", KEYCLOAK_PASSWORD);
    }

    private static Connection connect(String database, String user, String password) throws SQLException {
        PostgreSQLContainer postgres = started();
        String url = "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getFirstMappedPort() + "/" + database;
        return DriverManager.getConnection(url, user, password);
    }
}
