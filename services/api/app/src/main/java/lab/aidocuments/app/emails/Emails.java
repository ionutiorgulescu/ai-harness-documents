package lab.aidocuments.app.emails;

/**
 * Sends email (ADR 0010): like a NestJS provider token with a Brevo class behind it, so tests can
 * swap in a fake.
 */
public interface Emails {

    /** Sends {@code email}, or throws: the outbox retries a failure. */
    void send(Email email);
}
