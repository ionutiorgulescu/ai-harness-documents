package lab.aidocuments.app.applications;

import org.springframework.data.repository.Repository;

/** The outbox. Adding rows, for now; the relay (step 4.5) reads and marks them. */
interface OutboxRows extends Repository<OutboxRow, Long> {

    /** Inserts, as long as {@code row.id()} is null. */
    OutboxRow save(OutboxRow row);
}
