package lab.aidocuments.app.outbox;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** A row of {@code outbox} (V4, ADR 0028): one thing to send, and how sending it has gone. */
@Table("outbox")
public record OutboxRow(
        @Id @Nullable Long id,
        String kind,
        Jsonb payload,
        Instant createdAt,
        Instant dueAt,
        int attempts,
        @Nullable String lastError,
        @Nullable Instant sentAt) {

    public static final String TO_AGENT = "application-to-agent";
    public static final String RECEIVED_EMAIL = "application-received-email";
    public static final String DECIDED_EMAIL = "application-decided-email";

    /** A new row, due now. */
    public static OutboxRow due(String kind, Jsonb payload, Instant now) {
        return new OutboxRow(null, kind, payload, now, now, 0, null, null);
    }

    /** Spring Data JDBC sets the generated id through this after an insert. */
    OutboxRow withId(Long id) {
        return new OutboxRow(id, kind, payload, createdAt, dueAt, attempts, lastError, sentAt);
    }
}
