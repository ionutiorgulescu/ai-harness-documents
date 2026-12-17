package lab.aidocuments.app.readings;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The rows the worker reads and writes (V4, V6), in plain SQL: it needs a few columns of an
 * application, not the whole aggregate the applications package saves.
 */
@Component
class ReadingStore {

    private final JdbcClient jdbc;

    ReadingStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Application(String caseTypeId, int caseTypeVersion, Instant sentAt) {}

    Optional<Application> application(UUID id) {
        return jdbc.sql("SELECT case_type_id, case_type_version, sent_at FROM applications WHERE id = ?")
                .param(id)
                .query((row, n) -> new Application(
                        row.getString("case_type_id"),
                        row.getInt("case_type_version"),
                        row.getObject("sent_at", OffsetDateTime.class).toInstant()))
                .optional();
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

    /** The ids of the application's documents already read. */
    Set<String> read(UUID applicationId) {
        return new HashSet<>(jdbc.sql("SELECT document_id FROM readings WHERE application_id = ?")
                .param(applicationId)
                .query(String.class)
                .list());
    }

    /** Saves a reading; one already saved for this document stays as it is (read once, ADR 0036). */
    void save(UUID applicationId, String documentId, GatewayClient.Reading reading, byte[] sealedFields, Instant at) {
        jdbc.sql("""
                        INSERT INTO readings (application_id, document_id, provider, model, model_version, pages,
                            duration_ms, fields_read, fields_not_read, fields, read_at)
                        VALUES (:application, :document, :provider, :model, :version, :pages,
                            :duration, :read, :notRead, :fields, :at)
                        ON CONFLICT ON CONSTRAINT readings_once DO NOTHING""")
                .param("application", applicationId)
                .param("document", documentId)
                .param("provider", reading.provider())
                .param("model", reading.model())
                .param("version", reading.modelVersion())
                .param("pages", reading.pages())
                .param("duration", reading.durationMs())
                .param("read", reading.fieldsRead())
                .param("notRead", reading.fieldsNotRead())
                .param("fields", sealedFields)
                // Postgres keeps microseconds; the same instant as the clock gave, to the microsecond.
                .param("at", OffsetDateTime.ofInstant(at.truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC))
                .update();
    }

    /** Moves the status forward, only from {@code from} (ADR 0037). True when it moved. */
    boolean moveStatus(UUID applicationId, String from, String to) {
        return jdbc.sql("UPDATE applications SET status = :to WHERE id = :id AND status = :from")
                        .param("to", to)
                        .param("id", applicationId)
                        .param("from", from)
                        .update()
                == 1;
    }
}
