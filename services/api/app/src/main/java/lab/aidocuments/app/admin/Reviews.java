package lab.aidocuments.app.admin;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lab.aidocuments.app.outbox.OutboxRow;
import lab.aidocuments.core.casetypes.CaseTypes;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * An admin's decision, written once (ADR 0043): the status, the review, the access-log row and the
 * email, all in one transaction or none of them.
 */
@Component
class Reviews {

    /** What deciding came to; the controller's {@code switch} must handle each. */
    sealed interface Reviewed {}

    record Saved(AdminViews.Review review) implements Reviewed {}

    /** Not {@code with-admin}: decided already, by an admin or the agent, or not decided yet. */
    record NotWithAdmin() implements Reviewed {}

    record NoSuchApplication() implements Reviewed {}

    private record Application(@Nullable String email, String caseTypeId, int caseTypeVersion) {}

    private final JdbcClient jdbc;
    private final AccessLog log;
    private final CaseTypes caseTypes;
    private final JsonMapper json;
    private final Clock clock;

    Reviews(JdbcClient jdbc, AccessLog log, CaseTypes caseTypes, JsonMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.log = log;
        this.caseTypes = caseTypes;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    Reviewed decide(UUID id, String admin, ReviewRequest request) {
        Application application = jdbc.sql("""
                        SELECT applicant_email, case_type_id, case_type_version FROM applications WHERE id = ?""")
                .param(id)
                .query((row, number) -> new Application(
                        row.getString("applicant_email"),
                        row.getString("case_type_id"),
                        row.getInt("case_type_version")))
                .optional()
                .orElse(null);
        if (application == null) {
            return new NoSuchApplication();
        }
        Choice choice = switch (request) {
            case ReviewRequest.Approve _ -> new Choice("approve", null, "accepted", AccessLog.Action.APPROVED);
            case ReviewRequest.Reject reject ->
                new Choice("reject", reject.reason().strip(), "rejected", AccessLog.Action.REJECTED);
        };
        // The gate: a second admin at the same moment waits for this row's lock, then finds it
        // no longer with-admin and changes nothing (the first decision wins).
        int moved = jdbc.sql("UPDATE applications SET status = :to WHERE id = :id AND status = 'with-admin'")
                .param("to", choice.status())
                .param("id", id)
                .update();
        if (moved == 0) {
            return new NotWithAdmin();
        }
        OffsetDateTime at = OffsetDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
        jdbc.sql("""
                        INSERT INTO reviews (application_id, admin_subject, decision, reason, decided_at)
                        VALUES (:id, :admin, :decision, :reason, :at)""")
                .param("id", id)
                .param("admin", admin)
                .param("decision", choice.decision())
                .param("reason", choice.reason())
                .param("at", at)
                .update();
        log.record(admin, choice.action(), id, null);
        String email = application.email();
        if (email != null) {
            jdbc.sql("""
                            INSERT INTO outbox (kind, payload, created_at, due_at)
                            VALUES (:kind, :payload::jsonb, :at, :at)""")
                    .param("kind", OutboxRow.DECIDED_EMAIL)
                    .param("payload", email(id, email, application, choice))
                    .param("at", at)
                    .update();
        }
        return new Saved(new AdminViews.Review(choice.decision(), choice.reason(), at.toInstant()));
    }

    /** The decision, as each table spells it. */
    private record Choice(String decision, @Nullable String reason, String status, AccessLog.Action action) {}

    /** The agent's decided email, saying a person checked it, with the admin's reason as the one reason. */
    private String email(UUID id, String to, Application application, Choice choice) {
        String title = caseTypes
                .version(application.caseTypeId(), application.caseTypeVersion())
                .orElseThrow(() -> new IllegalStateException("case type " + application.caseTypeId() + " isn't loaded"))
                .title();
        ObjectNode payload = json.createObjectNode()
                .put("applicationId", id.toString())
                .put("to", to)
                .put("caseTypeTitle", title)
                .put("outcome", choice.status())
                .put("byPerson", true);
        String reason = choice.reason();
        if (reason != null) {
            payload.putArray("reasons").add(reason);
        }
        return json.writeValueAsString(payload);
    }
}
