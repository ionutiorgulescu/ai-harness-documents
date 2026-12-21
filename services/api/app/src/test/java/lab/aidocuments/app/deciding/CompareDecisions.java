package lab.aidocuments.app.deciding;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import lab.aidocuments.app.DevDatabase;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A dev command (phase 7.7): each synthetic case's outcome next to the ones its {@code values.json}
 * expects, then how many reached one.
 *
 * <p>A case's application is the newest one whose uploaded files all have the SHA-256 of the case's
 * own files, so real applications are never matched. It prints the rules that didn't pass, by id,
 * and the reasons, which are the case type's own words: never a document's values.
 *
 * <p>Run with {@code pnpm decisions:compare}, or {@code pnpm decisions:compare --args "<folder of cases>"};
 * the folder defaults to {@code .local/synthetic-documents}.
 */
public final class CompareDecisions {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final PrintStream OUT = new PrintStream(System.out, true, StandardCharsets.UTF_8);
    private static final Map<String, String> EXPECTED_AS = Map.of(
            "accepted", "accept",
            "rejected", "reject",
            "with-admin", "admin");

    private CompareDecisions() {}

    public static void main(String[] args) throws IOException, SQLException {
        if (args.length > 1) {
            OUT.println("Usage: pnpm decisions:compare [--args \"<folder of cases>\"]");
            System.exit(2);
        }
        Path cases = Path.of(args.length == 1 ? args[0] : ".local/synthetic-documents");
        List<Path> folders;
        try (Stream<Path> all = Files.list(cases)) {
            folders = all.filter(folder -> Files.isRegularFile(folder.resolve("values.json")))
                    .sorted()
                    .toList();
        }
        if (folders.isEmpty()) {
            OUT.println("No cases in " + cases + ": make them with pnpm documents:make");
            System.exit(2);
        }

        int reached = 0;
        int decided = 0;
        try (Connection db = DevDatabase.connect()) {
            Map<UUID, Map<String, String>> uploads = uploads(db);
            for (Path folder : folders) {
                JsonNode values = JSON.readTree(Files.readString(folder.resolve("values.json")));
                List<String> expected = new ArrayList<>();
                values.path("expected").forEach(outcome -> expected.add(outcome.asString()));
                String name = folder.getFileName().toString();
                @Nullable UUID id = application(db, files(folder, values), uploads);
                if (id == null) {
                    OUT.printf("%n  --    %-26s not sent yet; expected %s%n", name, String.join(" or ", expected));
                    continue;
                }
                String status = status(db, id);
                @Nullable String outcome = EXPECTED_AS.get(status);
                if (outcome == null) {
                    OUT.printf(
                            "%n  --    %-26s %s, not decided yet; expected %s%n",
                            name, status, String.join(" or ", expected));
                    continue;
                }
                decided++;
                boolean ok = expected.contains(outcome);
                if (ok) {
                    reached++;
                }
                OUT.printf(
                        "%n  %-5s %-26s %s; expected %s (%s)%n",
                        ok ? "ok" : "WRONG", name, outcome, String.join(" or ", expected), id);
                for (String rule : notPassed(db, id)) {
                    OUT.println("          " + rule);
                }
                for (String reason : reasons(db, id)) {
                    OUT.println("          - " + reason);
                }
            }
        }
        OUT.printf(
                "%n%d cases: %d decided, %d of them as expected; %d not decided yet%n",
                folders.size(), decided, reached, folders.size() - decided);
    }

    /** Each application's uploads: document id to SHA-256. */
    private static Map<UUID, Map<String, String>> uploads(Connection db) throws SQLException {
        Map<UUID, Map<String, String>> uploads = new HashMap<>();
        try (PreparedStatement query =
                        db.prepareStatement("SELECT application_id, document_id, sha256 FROM application_documents");
                ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
                uploads.computeIfAbsent(rows.getObject("application_id", UUID.class), id -> new HashMap<>())
                        .put(rows.getString("document_id"), rows.getString("sha256"));
            }
        }
        return uploads;
    }

    /** The case's files: document id to SHA-256. */
    private static Map<String, String> files(Path folder, JsonNode values) throws IOException {
        Map<String, String> files = new HashMap<>();
        for (var document : values.path("documents").properties()) {
            Path file = folder.resolve(document.getValue().path("file").asString());
            if (Files.isRegularFile(file)) {
                files.put(document.getKey(), DevDatabase.sha256(file));
            }
        }
        return files;
    }

    /** The newest application whose uploads are exactly the case's files; null when none is. */
    private static @Nullable UUID application(
            Connection db, Map<String, String> files, Map<UUID, Map<String, String>> uploads) throws SQLException {
        try (PreparedStatement query = db.prepareStatement("SELECT id FROM applications ORDER BY sent_at DESC");
                ResultSet rows = query.executeQuery()) {
            while (rows.next()) {
                UUID id = rows.getObject("id", UUID.class);
                if (!files.isEmpty() && files.equals(uploads.get(id))) {
                    return id;
                }
            }
        }
        return null;
    }

    private static String status(Connection db, UUID id) throws SQLException {
        try (PreparedStatement query = db.prepareStatement("SELECT status FROM applications WHERE id = ?")) {
            query.setObject(1, id);
            try (ResultSet rows = query.executeQuery()) {
                rows.next();
                return rows.getString("status");
            }
        }
    }

    /** The rules that didn't pass, in the order they ran: "rule-id: result". */
    private static List<String> notPassed(Connection db, UUID id) throws SQLException {
        List<String> rules = new ArrayList<>();
        try (PreparedStatement query = db.prepareStatement("""
                SELECT rule_id, result FROM audit_steps
                WHERE application_id = ? AND kind IN ('fixed-rule', 'model-rule') AND result <> 'passed'
                ORDER BY step""")) {
            query.setObject(1, id);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    rules.add(rows.getString("rule_id") + ": " + rows.getString("result"));
                }
            }
        }
        return rules;
    }

    /** The decision's reasons: the case type's words for each rule that failed. */
    private static List<String> reasons(Connection db, UUID id) throws SQLException {
        List<String> reasons = new ArrayList<>();
        try (PreparedStatement query =
                db.prepareStatement("SELECT reasons::text FROM decisions WHERE application_id = ?")) {
            query.setObject(1, id);
            try (ResultSet rows = query.executeQuery()) {
                if (rows.next()) {
                    JSON.readTree(rows.getString(1)).forEach(reason -> reasons.add(reason.asString()));
                }
            }
        }
        return reasons;
    }
}
