package lab.aidocuments.app.applications;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The steps an application has reached, with when (ADR 0045), from rows already stored: sent from
 * the application, read from its readings, then the agent's decision and an admin's review. These
 * belong to other packages, so they are read with plain SQL through JdbcClient (ADR 0026).
 */
@Component
class Timelines {

    /** A step as the contract's TimelineStep spells it. Never says who decided. */
    record Step(String step, Instant at) {}

    private final JdbcClient jdbc;

    Timelines(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Step> of(ApplicationRow row) {
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("sent", row.sentAt()));
        // Read once every document is: no row at all until then.
        jdbc.sql("""
                        SELECT max(read_at) AS at FROM readings WHERE application_id = :id
                        HAVING count(*) = :documents""")
                .param("id", row.id())
                .param("documents", row.documents().size())
                .query((result, number) -> new Step("read", instant(result.getObject("at", OffsetDateTime.class))))
                .optional()
                .ifPresent(steps::add);
        // The agent's outcome: accepted, rejected or with-admin, as the contract spells them.
        jdbc.sql("SELECT outcome AS step, decided_at AS at FROM decisions WHERE application_id = ?")
                .param(row.id())
                .query(this::step)
                .optional()
                .ifPresent(steps::add);
        // An admin's decision, in the same words as the agent's, so who decided doesn't show.
        jdbc.sql("""
                        SELECT CASE decision WHEN 'approve' THEN 'accepted' ELSE 'rejected' END AS step,
                            decided_at AS at
                        FROM reviews WHERE application_id = ?""").param(row.id()).query(this::step).optional().ifPresent(steps::add);
        return steps;
    }

    private Step step(ResultSet result, int number) throws SQLException {
        return new Step(result.getString("step"), instant(result.getObject("at", OffsetDateTime.class)));
    }

    private static Instant instant(OffsetDateTime time) {
        return time.toInstant();
    }
}
