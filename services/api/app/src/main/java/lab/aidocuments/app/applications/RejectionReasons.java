package lab.aidocuments.app.applications;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * A rejected application's reasons, from its decision (V7). The decision belongs to deciding, not
 * to this package's aggregate, so it is read with plain SQL through JdbcClient (ADR 0026).
 */
@Component
class RejectionReasons {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    RejectionReasons(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** The case type's reasons, in the rules' order; none when it wasn't rejected. */
    List<String> of(UUID applicationId) {
        return jdbc.sql("SELECT reasons::text FROM decisions WHERE application_id = ? AND outcome = 'rejected'")
                .param(applicationId)
                .query(String.class)
                .optional()
                .map(reasons -> List.of(json.readValue(reasons, String[].class)))
                .orElse(List.of());
    }
}
