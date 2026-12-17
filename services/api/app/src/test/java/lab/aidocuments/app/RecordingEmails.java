package lab.aidocuments.app;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import lab.aidocuments.app.emails.Email;
import lab.aidocuments.app.emails.Emails;

/** {@link Emails} for the tests (ADR 0010): keeps what would be sent, or fails when told to. */
final class RecordingEmails implements Emails {

    private final List<Email> sent = new CopyOnWriteArrayList<>();
    private volatile boolean failing;

    @Override
    public void send(Email email) {
        if (failing) {
            throw new IllegalStateException("the relay is away (a test said so)");
        }
        sent.add(email);
    }

    List<Email> sent() {
        return List.copyOf(sent);
    }

    void failing(boolean failing) {
        this.failing = failing;
    }
}
