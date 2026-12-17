package lab.aidocuments.app.applications;

import java.util.List;
import lab.aidocuments.app.outbox.OutboxRow;
import lab.aidocuments.app.outbox.OutboxRows;
import org.springframework.data.jdbc.core.JdbcAggregateOperations;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves an application, its documents and its outbox rows in one transaction (ADR 0028): either
 * all of them are stored, or none.
 */
@Component
class ApplicationStore {

    private final JdbcAggregateOperations aggregates;
    private final OutboxRows outbox;

    ApplicationStore(JdbcAggregateOperations aggregates, OutboxRows outbox) {
        this.aggregates = aggregates;
        this.outbox = outbox;
    }

    @Transactional
    void save(ApplicationRow application, List<OutboxRow> toSend) {
        aggregates.insert(application); // insert, not save: the id is already set
        toSend.forEach(outbox::save);
    }
}
