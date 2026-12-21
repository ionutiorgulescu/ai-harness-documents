package lab.aidocuments.app.deciding;

import java.util.ArrayList;
import java.util.List;
import lab.aidocuments.app.emails.Email;
import lab.aidocuments.app.emails.Emails;
import lab.aidocuments.app.outbox.OutboxRow;
import lab.aidocuments.app.outbox.OutboxSender;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The decision email (ADR 0041, 0043): accepted, or rejected with every reason, saying when a
 * person decided it. The reasons are the case
 * type's own text; nothing from the form or the documents is in it (ADR 0010).
 */
@Component
class DecidedEmailSender implements OutboxSender {

    private final Emails emails;
    private final JsonMapper json;

    DecidedEmailSender(Emails emails, JsonMapper json) {
        this.emails = emails;
        this.json = json;
    }

    @Override
    public String kind() {
        return OutboxRow.DECIDED_EMAIL;
    }

    @Override
    public void send(String payload) {
        JsonNode decided = json.readTree(payload);
        String to = decided.path("to").asString();
        String title = decided.path("caseTypeTitle").asString();
        String reference = decided.path("applicationId").asString();
        // An admin's decision says so (ADR 0043); the agent's says only that it was checked.
        String checked = decided.path("byPerson").asBoolean(false) ? "checked by a person on our team" : "checked";
        if ("accepted".equals(decided.path("outcome").asString())) {
            emails.send(
                    new Email(to, "Your application was accepted: " + title, """
                    Hello,

                    Your application "%s" was %s and accepted.

                    Your reference: %s

                    Document checks
                    """.formatted(title, checked, reference)));
            return;
        }
        List<String> reasons = new ArrayList<>();
        decided.path("reasons").forEach(reason -> reasons.add("- " + reason.asString()));
        emails.send(new Email(to, "Your application was not accepted: " + title, """
                Hello,

                Your application "%s" was %s and not accepted, because:

                %s

                You can send a new application with these corrected.

                Your reference: %s

                Document checks
                """.formatted(
                        title, checked, String.join("\n", reasons), reference)));
    }
}
