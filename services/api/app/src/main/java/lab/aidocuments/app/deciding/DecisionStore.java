package lab.aidocuments.app.deciding;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The rows deciding reads and writes (V4, V6, V7), in plain SQL through JdbcClient (ADR 0026): a
 * decision is saved only if none exists yet ({@code ON CONFLICT DO NOTHING}) and the status moves
 * only from the one expected, which Spring Data's repositories can't say.
 */
@Component
class DecisionStore {

    private final JdbcClient jdbc;

    DecisionStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Application(
            String caseTypeId,
            int caseTypeVersion,
            Instant sentAt,
            String formValues,
            @Nullable String email) {}

    /** One {@code audit_steps} row, ready to insert: {@code encrypted} is the sealed secret. */
    @SuppressWarnings("ArrayRecordComponent") // only carried to the insert, never compared
    record SealedStep(
            int step,
            String kind,
            @Nullable String ruleId,
            @Nullable String result,
            String detail,
            byte @Nullable [] encrypted) {}

    /** The decision's own row. {@code reasons} and {@code escalations} are JSON arrays. */
    record Decided(String outcome, String caseTypeId, int caseTypeVersion, String reasons, String escalations) {}

    /** An email to put in the outbox with the decision: its kind and JSON payload. */
    record ToSend(String kind, String payload) {}

    Optional<Application> application(UUID id) {
        return jdbc.sql("""
                        SELECT case_type_id, case_type_version, sent_at, form_values::text AS form_values,
                            applicant_email
                        FROM applications WHERE id = ?""")
                .param(id)
                .query((row, n) -> new Application(
                        row.getString("case_type_id"),
                        row.getInt("case_type_version"),
                        row.getObject("sent_at", OffsetDateTime.class).toInstant(),
                        row.getString("form_values"),
                        row.getString("applicant_email")))
                .optional();
    }

    boolean decided(UUID applicationId) {
        return jdbc.sql("SELECT count(*) FROM decisions WHERE application_id = ?")
                        .param(applicationId)
                        .query(Integer.class)
                        .single()
                > 0;
    }

    /** The application's readings, still encrypted, by document id. */
    Map<String, byte[]> readings(UUID applicationId) {
        Map<String, byte[]> stored = new LinkedHashMap<>();
        jdbc.sql("SELECT document_id, fields FROM readings WHERE application_id = ?")
                .param(applicationId)
                .query(row -> {
                    stored.put(row.getString("document_id"), row.getBytes("fields"));
                });
        return stored;
    }

    /** The application's documents: S3 key by document id. */
    Map<String, String> documents(UUID applicationId) {
        Map<String, String> keys = new LinkedHashMap<>();
        jdbc.sql("SELECT document_id, s3_key FROM application_documents WHERE application_id = ?")
                .param(applicationId)
                .query(row -> {
                    keys.put(row.getString("document_id"), row.getString("s3_key"));
                });
        return keys;
    }

    /** Moves the status forward, only from {@code from} (ADR 0041). True when it moved. */
    boolean moveStatus(UUID applicationId, String from, String to) {
        return jdbc.sql("UPDATE applications SET status = :to WHERE id = :id AND status = :from")
                        .param("to", to)
                        .param("id", applicationId)
                        .param("from", from)
                        .update()
                == 1;
    }

    /**
     * The decision, its audit steps, the status and the email, in one transaction (ADR 0041).
     * False, with nothing written, when the application was already decided: by an earlier copy
     * of the message, or by another worker at the same moment.
     */
    @Transactional
    boolean save(UUID applicationId, Decided decided, List<SealedStep> steps, @Nullable ToSend email, Instant now) {
        OffsetDateTime at = OffsetDateTime.ofInstant(now.truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
        int inserted = jdbc.sql("""
                        INSERT INTO decisions (application_id, outcome, case_type_id, case_type_version, reasons,
                            escalations, decided_at)
                        VALUES (:application, :outcome, :caseType, :version, :reasons::jsonb, :escalations::jsonb, :at)
                        ON CONFLICT (application_id) DO NOTHING""")
                .param("application", applicationId)
                .param("outcome", decided.outcome())
                .param("caseType", decided.caseTypeId())
                .param("version", decided.caseTypeVersion())
                .param("reasons", decided.reasons())
                .param("escalations", decided.escalations())
                .param("at", at)
                .update();
        if (inserted == 0) {
            return false;
        }
        for (SealedStep step : steps) {
            jdbc.sql("""
                            INSERT INTO audit_steps (application_id, step, kind, rule_id, result, detail, sealed, at)
                            VALUES (:application, :step, :kind, :rule, :result, :detail::jsonb, :sealed, :at)""")
                    .param("application", applicationId)
                    .param("step", step.step())
                    .param("kind", step.kind())
                    .param("rule", step.ruleId())
                    .param("result", step.result())
                    .param("detail", step.detail())
                    .param("sealed", step.encrypted())
                    .param("at", at)
                    .update();
        }
        if (!moveStatus(applicationId, "checking", decided.outcome())) {
            // Rolls the decision back: the message stays, and the next try finds out why.
            throw new IllegalStateException("Application " + applicationId + " wasn't being checked");
        }
        if (email != null) {
            jdbc.sql("""
                            INSERT INTO outbox (kind, payload, created_at, due_at)
                            VALUES (:kind, :payload::jsonb, :at, :at)""")
                    .param("kind", email.kind())
                    .param("payload", email.payload())
                    .param("at", at)
                    .update();
        }
        return true;
    }
}
