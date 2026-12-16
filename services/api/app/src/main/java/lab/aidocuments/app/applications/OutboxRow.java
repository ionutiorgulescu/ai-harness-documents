package lab.aidocuments.app.applications;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** A row of {@code outbox} (V4, ADR 0028): one thing to send, and how sending it has gone. */
@Table("outbox")
record OutboxRow(
        @Id @Nullable Long id,
        String kind,
        Jsonb payload,
        Instant createdAt,
        Instant dueAt,
        int attempts,
        @Nullable String lastError,
        @Nullable Instant sentAt) {

    static final String TO_AGENT = "application-to-agent";
    static final String RECEIVED_EMAIL = "application-received-email";

    /** A new row, due now. */
    static OutboxRow due(String kind, Jsonb payload, Instant now) {
        return new OutboxRow(null, kind, payload, now, now, 0, null, null);
    }

    /** Spring Data JDBC sets the generated id through this after an insert. */
    OutboxRow withId(Long id) {
        return new OutboxRow(id, kind, payload, createdAt, dueAt, attempts, lastError, sentAt);
    }
}
