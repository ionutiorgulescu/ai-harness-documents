package lab.aidocuments.app.applications;

import lab.aidocuments.app.emails.Email;
import lab.aidocuments.app.emails.Emails;
import lab.aidocuments.app.outbox.OutboxRow;
import lab.aidocuments.app.outbox.OutboxSender;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The "we received your application" email (ADR 0028), to the account's verified address. It says
 * which case type and gives the application's id, and nothing from the form or the documents
 * (ADR 0010).
 */
@Component
class ReceivedEmailSender implements OutboxSender {

    private final Emails emails;
    private final JsonMapper json;

    ReceivedEmailSender(Emails emails, JsonMapper json) {
        this.emails = emails;
        this.json = json;
    }

    @Override
    public String kind() {
        return OutboxRow.RECEIVED_EMAIL;
    }

    @Override
    public void send(String payload) {
        JsonNode received = json.readTree(payload);
        String title = received.path("caseTypeTitle").asString();
        emails.send(new Email(received.path("to").asString(), "We received your application: " + title, """
                Hello,

                We received your application "%s" and are checking it now. We will email you
                again when it has been decided.

                Your reference: %s

                Document checks
                """.formatted(
                        title, received.path("applicationId").asString())));
    }
}
