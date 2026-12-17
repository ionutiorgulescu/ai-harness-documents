package lab.aidocuments.app.readings;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A dev command (phase 6.7): an application's readings, decrypted, next to the values its synthetic
 * documents were made from ({@code values.json}, written by {@code pnpm documents:make}). Prints
 * each field and how many were right.
 *
 * <p>Values are printed only when every uploaded file is the case's own synthetic file, matched by
 * its SHA-256. For any other application (real documents) it prints field ids and verdicts only, so
 * personal data never reaches a terminal.
 *
 * <p>Run with {@code pnpm readings:compare "<case folder> [application id]"}; without an id, the
 * newest application is compared. Settings come from the environment (the Gradle task passes .env)
 * or else the defaults in application.yaml, as the API itself does.
 */
public final class CompareReadings {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final PrintStream OUT = new PrintStream(System.out, true, StandardCharsets.UTF_8);

    private CompareReadings() {}

    public static void main(String[] args) throws IOException, SQLException {
        if (args.length < 1 || args.length > 2) {
            OUT.println("Usage: pnpm readings:compare \"<case folder> [application id]\"");
            System.exit(2);
        }
        Path folder = Path.of(args[0]);
        JsonNode truth =
                JSON.readTree(Files.readString(folder.resolve("values.json"))).path("documents");
        String yaml = applicationYaml();
        String url = "jdbc:postgresql://" + setting(yaml, "POSTGRES_HOST") + ":" + setting(yaml, "POSTGRES_PORT") + "/"
                + setting(yaml, "POSTGRES_DB");
        ReadingCodec codec = new ReadingCodec(setting(yaml, "READINGS_ENCRYPTION_KEY"));

        try (Connection db =
                DriverManager.getConnection(url, setting(yaml, "APP_DB_USER"), setting(yaml, "APP_DB_PASSWORD"))) {
            UUID id = args.length == 2 ? UUID.fromString(args[1]) : newest(db);
            OUT.println("Application " + id + ", status " + status(db, id));
            boolean synthetic = synthetic(db, id, folder, truth);
            if (!synthetic) {
                OUT.println("Its files aren't this case's synthetic files: verdicts only, no values.");
            }
            Tally tally = new Tally(synthetic);
            try (PreparedStatement query = db.prepareStatement("""
                    SELECT document_id, provider, model, model_version, duration_ms, fields
                    FROM readings WHERE application_id = ? ORDER BY document_id""")) {
                query.setObject(1, id);
                try (ResultSet rows = query.executeQuery()) {
                    while (rows.next()) {
                        String document = rows.getString("document_id");
                        OUT.printf(
                                "%n%s, read by %s %s (%s) in %.1f s%n",
                                document,
                                rows.getString("provider"),
                                rows.getString("model"),
                                rows.getString("model_version"),
                                rows.getInt("duration_ms") / 1000.0);
                        JsonNode fields = JSON.readTree(codec.open(rows.getBytes("fields"), id, document));
                        JsonNode expected = truth.path(document).path("fields");
                        for (JsonNode field : fields) {
                            tally.add(field, expected.path(field.path("id").asString()));
                        }
                    }
                }
            }
            OUT.printf(
                    "%n%d fields: %d right, %d right but written differently, %d wrong, %d not read%n",
                    tally.total(), tally.right, tally.sameWords, tally.wrong, tally.notRead);
        }
    }

    /** Counts and prints each field's comparison. */
    private static final class Tally {
        private final boolean showValues;
        int right;
        int sameWords;
        int wrong;
        int notRead;

        Tally(boolean showValues) {
            this.showValues = showValues;
        }

        int total() {
            return right + sameWords + wrong + notRead;
        }

        void add(JsonNode field, JsonNode expected) {
            String id = field.path("id").asString();
            if (!field.path("status").asString().equals("read")) {
                notRead++;
                print(
                        "  --    %s: not read (%s)",
                        "generated %s", id, field.path("reason").asString(), expected);
                return;
            }
            JsonNode value = field.path("value");
            if (same(value, expected)) {
                right++;
                print("  ok    %s", "%s", id, value);
            } else if (value.isString()
                    && expected.isString()
                    && words(value.asString()).equals(words(expected.asString()))) {
                sameWords++;
                print("  ~     %s: same words", "read %s, generated %s", id, value, expected);
            } else {
                wrong++;
                print("  WRONG %s", "read %s, generated %s", id, value, expected);
            }
        }

        /** The verdict, then the values only when they are synthetic. */
        private void print(String verdict, String values, Object... args) {
            int verdictArgs = verdict.split("%s", -1).length - 1;
            String line = String.format(Locale.ROOT, verdict, Arrays.copyOf(args, verdictArgs));
            if (showValues) {
                line += ": " + String.format(Locale.ROOT, values, Arrays.copyOfRange(args, verdictArgs, args.length));
            }
            OUT.println(line);
        }
    }

    private static boolean same(JsonNode value, JsonNode expected) {
        if (value.isNumber() && expected.isNumber()) {
            return value.decimalValue().compareTo(expected.decimalValue()) == 0;
        }
        if (value.isNumber() && expected.isString()) {
            return value.decimalValue().compareTo(new BigDecimal(expected.asString())) == 0;
        }
        return value.equals(expected);
    }

    /** The words of a name, without case, accents or order: "IONESCU ANDREEA" = "Andreea Ionescu". */
    private static String words(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        String[] parts = plain.split("[^a-z0-9]+", -1);
        Arrays.sort(parts);
        return String.join(" ", parts).strip();
    }

    /** True when each uploaded file has the SHA-256 of the case's file for that document. */
    private static boolean synthetic(Connection db, UUID id, Path folder, JsonNode truth)
            throws SQLException, IOException {
        boolean any = false;
        try (PreparedStatement query =
                db.prepareStatement("SELECT document_id, sha256 FROM application_documents WHERE application_id = ?")) {
            query.setObject(1, id);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    String file = truth.path(rows.getString("document_id"))
                            .path("file")
                            .asString("");
                    Path path = folder.resolve(file);
                    if (file.isEmpty()
                            || !Files.isRegularFile(path)
                            || !sha256(path).equals(rows.getString("sha256"))) {
                        return false;
                    }
                    any = true;
                }
            }
        }
        return any;
    }

    private static String sha256(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java has SHA-256", e);
        }
    }

    private static UUID newest(Connection db) throws SQLException {
        try (PreparedStatement query =
                        db.prepareStatement("SELECT id FROM applications ORDER BY sent_at DESC LIMIT 1");
                ResultSet rows = query.executeQuery()) {
            if (!rows.next()) {
                throw new IllegalStateException("No application yet: send one from the web app first");
            }
            return rows.getObject("id", UUID.class);
        }
    }

    private static String status(Connection db, UUID id) throws SQLException {
        try (PreparedStatement query = db.prepareStatement("SELECT status FROM applications WHERE id = ?")) {
            query.setObject(1, id);
            try (ResultSet rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalStateException("No application " + id);
                }
                return rows.getString("status");
            }
        }
    }

    /** The environment's value, or else the default application.yaml gives: {@code ${NAME:default}}. */
    private static String setting(String yaml, String name) {
        @Nullable String value = System.getenv(name);
        if (value != null && !value.isBlank()) {
            return value;
        }
        Matcher found = Pattern.compile("\\$\\{" + name + ":([^}]*)}").matcher(yaml);
        if (!found.find()) {
            throw new IllegalStateException("application.yaml has no default for " + name);
        }
        return found.group(1);
    }

    private static String applicationYaml() throws IOException {
        try (InputStream in = Objects.requireNonNull(
                CompareReadings.class.getResourceAsStream("/application.yaml"),
                "application.yaml not on the classpath")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
