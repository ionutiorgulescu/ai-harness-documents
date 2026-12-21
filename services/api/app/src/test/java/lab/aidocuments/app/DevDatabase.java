package lab.aidocuments.app;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * What the dev commands share: the local database and its settings, read from the environment (the
 * Gradle tasks pass .env) or else the defaults in application.yaml, as the API itself does.
 */
public final class DevDatabase {

    private DevDatabase() {}

    /** A connection as the API's own user. */
    public static Connection connect() throws IOException, SQLException {
        String url = "jdbc:postgresql://" + setting("POSTGRES_HOST") + ":" + setting("POSTGRES_PORT") + "/"
                + setting("POSTGRES_DB");
        return DriverManager.getConnection(url, setting("APP_DB_USER"), setting("APP_DB_PASSWORD"));
    }

    /** The environment's value, or else the default application.yaml gives: {@code ${NAME:default}}. */
    public static String setting(String name) throws IOException {
        @Nullable String value = System.getenv(name);
        if (value != null && !value.isBlank()) {
            return value;
        }
        Matcher found = Pattern.compile("\\$\\{" + name + ":([^}]*)}").matcher(applicationYaml());
        if (!found.find()) {
            throw new IllegalStateException("application.yaml has no default for " + name);
        }
        return found.group(1);
    }

    /** A file's SHA-256, as the API records each upload's. */
    public static String sha256(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java has SHA-256", e);
        }
    }

    private static String applicationYaml() throws IOException {
        try (InputStream in = Objects.requireNonNull(
                DevDatabase.class.getResourceAsStream("/application.yaml"), "application.yaml not on the classpath")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
