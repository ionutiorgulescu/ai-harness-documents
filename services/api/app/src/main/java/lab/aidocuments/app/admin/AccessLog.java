package lab.aidocuments.app.admin;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Who saw or decided what, and when (ADR 0044): ids only, insert-only. A row is written before the
 * data it records is shown, so a view the log can't record doesn't happen.
 */
@Component
class AccessLog {

    /** What an admin did, as the {@code access_log.action} column spells it. */
    enum Action {
        OPENED_APPLICATION("opened-application"),
        OPENED_DOCUMENT("opened-document"),
        APPROVED("approved"),
        REJECTED("rejected");

        private final String word;

        Action(String word) {
            this.word = word;
        }
    }

    private final JdbcClient jdbc;
    private final Clock clock;

    AccessLog(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    void record(String adminSubject, Action action, UUID applicationId, @Nullable String documentId) {
        jdbc.sql("""
                        INSERT INTO access_log (admin_subject, action, application_id, document_id, at)
                        VALUES (:admin, :action, :application, :document, :at)""")
                .param("admin", adminSubject)
                .param("action", action.word)
                .param("application", applicationId)
                .param("document", documentId)
                .param("at", OffsetDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC))
                .update();
    }
}
