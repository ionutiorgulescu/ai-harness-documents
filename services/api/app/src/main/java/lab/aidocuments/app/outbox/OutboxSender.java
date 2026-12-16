package lab.aidocuments.app.outbox;

/** Sends one kind of outbox row: the relay hands each row to the sender for its kind. */
public interface OutboxSender {

    /** The {@code outbox.kind} this sends (V4's check lists them all). */
    String kind();

    /** Sends a row's payload (JSON), or throws: the relay then tries again later. */
    void send(String payload);
}
