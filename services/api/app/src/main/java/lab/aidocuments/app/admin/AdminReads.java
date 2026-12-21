package lab.aidocuments.app.admin;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lab.aidocuments.app.readings.ReadingCodec;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.CaseTypes;
import lab.aidocuments.core.casetypes.DocumentType;
import lab.aidocuments.core.casetypes.Rules;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * What admins read: the applications in a status, and one application with everything that was
 * decided and why. The readings and the audit log's values are decrypted here, with the keys they
 * were sealed with (ADR 0038, 0041); the caller logs the view first (ADR 0044).
 */
@Component
class AdminReads {

    private static final int MOST = 200;

    private final JdbcClient jdbc;
    private final CaseTypes caseTypes;
    private final ReadingCodec codec;
    private final JsonMapper json;

    AdminReads(JdbcClient jdbc, CaseTypes caseTypes, ReadingCodec codec, JsonMapper json) {
        this.jdbc = jdbc;
        this.caseTypes = caseTypes;
        this.codec = codec;
        this.json = json;
    }

    boolean exists(UUID id) {
        return jdbc.sql("SELECT count(*) FROM applications WHERE id = ?")
                        .param(id)
                        .query(Integer.class)
                        .single()
                > 0;
    }

    /** Where one of an application's files is kept, and what it is. */
    record StoredFile(String s3Key, String contentType, long sizeBytes) {}

    /** The file {@code documentId} of application {@code id}; empty when either is unknown. */
    Optional<StoredFile> file(UUID id, String documentId) {
        return jdbc.sql("""
                        SELECT s3_key, content_type, size_bytes FROM application_documents
                        WHERE application_id = ? AND document_id = ?""")
                .params(id, documentId)
                .query((row, number) -> new StoredFile(
                        row.getString("s3_key"), row.getString("content_type"), row.getLong("size_bytes")))
                .optional();
    }

    /** The applications in {@code status}: waiting for a person oldest first, others newest first. */
    List<AdminViews.Summary> list(Status status) {
        boolean waiting = status == Status.WITH_ADMIN;
        String order = waiting ? "ASC" : "DESC";
        List<AdminViews.Summary> summaries = new ArrayList<>();
        jdbc.sql("""
                        SELECT a.id, a.case_type_id, a.case_type_version, a.status, a.sent_at, d.decided_at
                        FROM applications a LEFT JOIN decisions d ON d.application_id = a.id
                        WHERE a.status = :status
                        ORDER BY a.sent_at %s, a.id
                        LIMIT %d""".formatted(order, MOST)).param("status", status.word()).query(row -> {
            UUID id = row.getObject("id", UUID.class);
            CaseType caseType = caseType(row.getString("case_type_id"), row.getInt("case_type_version"));
            OffsetDateTime decided = row.getObject("decided_at", OffsetDateTime.class);
            summaries.add(new AdminViews.Summary(
                    id,
                    ref(caseType),
                    row.getString("status"),
                    row.getObject("sent_at", OffsetDateTime.class).toInstant(),
                    decided == null ? null : decided.toInstant(),
                    waiting ? whyWithAdmin(id) : null));
        });
        return summaries;
    }

    /** The application as an admin reviews it; empty when there is none with that id. */
    Optional<AdminViews.Full> application(UUID id) {
        return jdbc.sql("""
                        SELECT case_type_id, case_type_version, status, sent_at, applicant_email,
                            form_values::text AS form_values
                        FROM applications WHERE id = ?""")
                .param(id)
                .query((row, number) -> {
                    CaseType caseType = caseType(row.getString("case_type_id"), row.getInt("case_type_version"));
                    AdminViews.Decision decision = decision(id);
                    return new AdminViews.Full(
                            id,
                            ref(caseType),
                            row.getString("status"),
                            row.getObject("sent_at", OffsetDateTime.class).toInstant(),
                            row.getString("applicant_email"),
                            values(row.getString("form_values")),
                            documents(id, caseType),
                            decision,
                            rules(id, caseType, decision),
                            review(id));
                })
                .optional();
    }

    /**
     * Why an application is with a person, in the case type's words, without personal data: each
     * rule that sent it there, as the review marks them.
     */
    private List<String> whyWithAdmin(UUID id) {
        List<String> why = new ArrayList<>();
        jdbc.sql("""
                        SELECT result, detail ->> 'ifFails' AS if_fails, detail ->> 'reason' AS reason
                        FROM audit_steps
                        WHERE application_id = ? AND kind IN ('fixed-rule', 'model-rule')
                        ORDER BY step""").param(id).query(row -> {
            String result = row.getString("result");
            String reason = row.getString("reason");
            switch (result) {
                case "failed" -> {
                    if ("admin".equals(row.getString("if_fails"))) {
                        why.add(reason);
                    }
                }
                case "unsure" -> why.add("Unsure: " + reason);
                case "not-run" -> why.add("Couldn't check, a field wasn't read: " + reason);
                default -> {
                    // passed: not why it's here
                }
            }
        });
        return why;
    }

    private AdminViews.@Nullable Decision decision(UUID id) {
        return jdbc.sql(
                        "SELECT outcome, decided_at, escalations::text AS escalations FROM decisions WHERE application_id = ?")
                .param(id)
                .query((row, number) -> {
                    List<String> escalations = new ArrayList<>();
                    json.readTree(row.getString("escalations")).forEach(word -> escalations.add(word.asString()));
                    return new AdminViews.Decision(
                            row.getString("outcome"),
                            row.getObject("decided_at", OffsetDateTime.class).toInstant(),
                            escalations);
                })
                .optional()
                .orElse(null);
    }

    /** Each document in the case type's order, with its reading decrypted once it is read. */
    private List<AdminViews.Document> documents(UUID id, CaseType caseType) {
        Map<String, AdminViews.Reading> readings = new HashMap<>();
        jdbc.sql("SELECT document_id, provider, model, fields FROM readings WHERE application_id = ?")
                .param(id)
                .query(row -> {
                    String document = row.getString("document_id");
                    JsonNode fields = json.readTree(codec.open(row.getBytes("fields"), id, document));
                    List<AdminViews.FieldReading> read = new ArrayList<>();
                    fields.forEach(field -> read.add(field(field)));
                    readings.put(
                            document, new AdminViews.Reading(row.getString("provider"), row.getString("model"), read));
                });
        Map<String, AdminViews.Document> sent = new LinkedHashMap<>();
        jdbc.sql("SELECT document_id, content_type, size_bytes FROM application_documents WHERE application_id = ?")
                .param(id)
                .query(row -> {
                    String document = row.getString("document_id");
                    sent.put(
                            document,
                            new AdminViews.Document(
                                    document,
                                    title(caseType, document),
                                    row.getString("content_type"),
                                    row.getLong("size_bytes"),
                                    readings.get(document)));
                });
        List<AdminViews.Document> ordered = new ArrayList<>();
        for (DocumentType type : caseType.documents()) {
            AdminViews.Document document = sent.remove(type.id());
            if (document != null) {
                ordered.add(document);
            }
        }
        ordered.addAll(sent.values()); // none, unless the case type lost a document it had
        return ordered;
    }

    private static AdminViews.FieldReading field(JsonNode field) {
        JsonNode value = field.path("value");
        Object plain = value.isMissingNode() || value.isNull()
                ? null
                : value.isNumber() ? value.decimalValue() : value.isBoolean() ? value.booleanValue() : value.asString();
        return new AdminViews.FieldReading(
                field.path("id").asString(),
                field.path("status").asString(),
                plain,
                text(field, "evidence"),
                field.has("page") ? field.path("page").asInt() : null,
                text(field, "reason"),
                text(field, "detail"));
    }

    /**
     * Each rule's result from the audit log, fixed then model as they ran, with what was sealed
     * decrypted. Empty before the agent decides.
     */
    private List<AdminViews.Rule> rules(UUID id, CaseType caseType, AdminViews.@Nullable Decision decision) {
        boolean withAdmin = decision != null && decision.outcome().equals("with-admin");
        Map<String, String> questions = new HashMap<>();
        for (Rules.Model rule : caseType.rules().model()) {
            questions.put(rule.id(), rule.question());
        }
        List<AdminViews.Rule> rules = new ArrayList<>();
        jdbc.sql("""
                        SELECT step, kind, rule_id, result, detail::text AS detail, sealed
                        FROM audit_steps
                        WHERE application_id = ? AND kind IN ('fixed-rule', 'model-rule')
                        ORDER BY step""").param(id).query(row -> {
            JsonNode detail = json.readTree(row.getString("detail"));
            byte[] sealed = row.getBytes("sealed");
            JsonNode secret = sealed == null
                    ? json.createObjectNode()
                    : json.readTree(codec.open(sealed, id, "audit/" + row.getInt("step")));
            String result = row.getString("result");
            String ifFails = detail.path("ifFails").asString();
            boolean sentToAdmin = withAdmin
                    && (result.equals("unsure")
                            || result.equals("not-run")
                            || (result.equals("failed") && ifFails.equals("admin")));
            String ruleId = row.getString("rule_id");
            String reason = detail.path("reason").asString();
            if (row.getString("kind").equals("fixed-rule")) {
                rules.add(new AdminViews.Rule(
                        ruleId,
                        "fixed",
                        result,
                        ifFails,
                        reason,
                        sentToAdmin,
                        detail.path("check").asString(),
                        strings(detail.path("fields")),
                        values(secret.path("values")),
                        strings(detail.path("missing")),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null));
            } else {
                rules.add(new AdminViews.Rule(
                        ruleId,
                        "model",
                        result,
                        ifFails,
                        reason,
                        sentToAdmin,
                        null,
                        null,
                        null,
                        null,
                        detail.path("document").asString(),
                        questions.get(ruleId),
                        detail.path("answer").asString(),
                        text(secret, "evidence"),
                        secret.has("page") ? secret.path("page").asInt() : null,
                        text(detail, "unsureReason")));
            }
        });
        return rules;
    }

    private AdminViews.@Nullable Review review(UUID id) {
        return jdbc.sql("SELECT decision, reason, decided_at FROM reviews WHERE application_id = ?")
                .param(id)
                .query((row, number) -> new AdminViews.Review(
                        row.getString("decision"),
                        row.getString("reason"),
                        row.getObject("decided_at", OffsetDateTime.class).toInstant()))
                .optional()
                .orElse(null);
    }

    private Map<String, Object> values(String stored) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : json.readTree(stored).properties()) {
            JsonNode value = entry.getValue();
            values.put(
                    entry.getKey(),
                    value.isNumber()
                            ? value.decimalValue()
                            : value.isBoolean() ? value.booleanValue() : value.asString());
        }
        return values;
    }

    private static List<Object> values(JsonNode array) {
        List<Object> values = new ArrayList<>();
        array.forEach(value -> values.add(value.isNumber() ? value.decimalValue() : value.asString()));
        return values;
    }

    private static List<String> strings(JsonNode array) {
        List<String> strings = new ArrayList<>();
        array.forEach(value -> strings.add(value.asString()));
        return strings;
    }

    private static @Nullable String text(JsonNode node, String name) {
        JsonNode value = node.path(name);
        return value.isString() ? value.asString() : null;
    }

    private CaseType caseType(String id, int version) {
        return caseTypes
                .version(id, version)
                .orElseThrow(() -> new IllegalStateException("case type " + id + " " + version + " isn't loaded"));
    }

    private static AdminViews.CaseTypeRef ref(CaseType caseType) {
        return new AdminViews.CaseTypeRef(caseType.id(), caseType.version(), caseType.title());
    }

    private static String title(CaseType caseType, String documentId) {
        return caseType.documents().stream()
                .filter(document -> document.id().equals(documentId))
                .map(DocumentType::title)
                .findFirst()
                .orElse(documentId);
    }
}
