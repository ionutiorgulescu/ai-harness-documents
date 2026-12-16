package lab.aidocuments.app.outbox;

import org.springframework.data.repository.Repository;

/** Adding rows to the outbox, in the caller's transaction; {@link OutboxRelay} sends them. */
public interface OutboxRows extends Repository<OutboxRow, Long> {

    /** Inserts, as long as {@code row.id()} is null. */
    OutboxRow save(OutboxRow row);
}
