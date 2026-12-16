package lab.aidocuments.app.outbox;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends what the outbox holds (ADR 0028). Each pass locks a batch of due rows with {@code FOR
 * UPDATE SKIP LOCKED}, so two API instances never take the same row, sends each, and marks it sent;
 * a failure is recorded and the row is due again later, waiting longer after each failure. A crash
 * after sending but before the commit sends that row again: the agent ignores a repeated message,
 * and a rare second email is accepted.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int LONGEST_ERROR = 1000;

    private final JdbcClient jdbc;
    private final Clock clock;
    private final OutboxProperties settings;
    private final Map<String, OutboxSender> senders;

    OutboxRelay(JdbcClient jdbc, Clock clock, OutboxProperties settings, List<OutboxSender> senders) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.settings = settings;
        this.senders = senders.stream().collect(Collectors.toMap(OutboxSender::kind, Function.identity()));
    }

    private record Due(long id, String kind, String payload, int attempts) {}

    /** One pass: sends every due row in a batch. Returns how many were sent. */
    @Transactional
    public int sendDue() {
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
        List<Due> due = jdbc.sql("""
                        SELECT id, kind, payload::text AS payload, attempts FROM outbox
                        WHERE sent_at IS NULL AND due_at <= :now
                        ORDER BY due_at, id
                        LIMIT :limit
                        FOR UPDATE SKIP LOCKED""")
                .param("now", now)
                .param("limit", settings.batchSize())
                .query((row, n) -> new Due(
                        row.getLong("id"), row.getString("kind"), row.getString("payload"), row.getInt("attempts")))
                .list();
        int sent = 0;
        for (Due row : due) {
            @Nullable String error = send(row);
            if (error == null) {
                jdbc.sql("UPDATE outbox SET sent_at = :now, attempts = attempts + 1, last_error = NULL WHERE id = :id")
                        .param("now", now)
                        .param("id", row.id())
                        .update();
                sent++;
            } else {
                int failures = row.attempts() + 1;
                Instant next = now.toInstant().plus(settings.retryAfter(failures));
                jdbc.sql("UPDATE outbox SET attempts = :attempts, last_error = :error, due_at = :next WHERE id = :id")
                        .param("attempts", failures)
                        .param("error", error)
                        .param("next", OffsetDateTime.ofInstant(next, ZoneOffset.UTC))
                        .param("id", row.id())
                        .update();
                // The payload holds personal data (an email address): the log names the row only.
                log.warn(
                        "Outbox row {} ({}) failed {} time(s), next try at {}: {}",
                        row.id(),
                        row.kind(),
                        failures,
                        next,
                        error);
            }
        }
        return sent;
    }

    /** Sends a row; returns null when it went, or else what went wrong. */
    private @Nullable String send(Due row) {
        OutboxSender sender = senders.get(row.kind());
        if (sender == null) {
            return "No sender for kind " + row.kind();
        }
        try {
            sender.send(row.payload());
            return null;
        } catch (RuntimeException e) {
            String error = e.getClass().getSimpleName() + ": " + e.getMessage();
            return error.length() > LONGEST_ERROR ? error.substring(0, LONGEST_ERROR) : error;
        }
    }
}
