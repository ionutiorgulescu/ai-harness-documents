package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lab.aidocuments.app.emails.Email;
import lab.aidocuments.app.outbox.Jsonb;
import lab.aidocuments.app.outbox.OutboxRelay;
import lab.aidocuments.app.outbox.OutboxRow;
import lab.aidocuments.app.outbox.OutboxRows;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.json.JsonMapper;

/**
 * The outbox relay (ADR 0028): what a saved application leaves in the outbox reaches the queue in
 * LocalStack and the (fake) email relay, and a failure is tried again later, not lost.
 */
class OutboxRelayTest extends ApiTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final byte[] PDF = "%PDF-1.7\n%%EOF\n".getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0};

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private OutboxRows outbox;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private SqsClient sqs;

    @AfterEach
    void relayWorksAgain() {
        EMAILS.failing(false);
    }

    /** Passes until no row is due now (other tests leave rows too). */
    private void sendEverythingDue() {
        for (int pass = 0; pass < 50 && due() > 0; pass++) {
            relay.sendDue();
        }
        assertThat(due()).isZero();
    }

    private int due() {
        return jdbc.sql("SELECT count(*) FROM outbox WHERE sent_at IS NULL AND due_at <= ?")
                .param(OffsetDateTime.ofInstant(CLOCK.instant(), ZoneOffset.UTC)) // the relay's clock
                .query(Integer.class)
                .single();
    }

    private Map<String, Object> row(long id) {
        return jdbc.sql("SELECT attempts, last_error, sent_at, due_at FROM outbox WHERE id = ?")
                .param(id)
                .query()
                .singleRow();
    }

    /** Takes messages off the queue until one mentions {@code text}. */
    private List<Message> queueMessagesUntil(String text) {
        String url =
                sqs.getQueueUrl(request -> request.queueName("applications")).queueUrl();
        List<Message> seen = new ArrayList<>();
        for (int round = 0; round < 10 && seen.stream().noneMatch(m -> m.body().contains(text)); round++) {
            List<Message> messages = sqs.receiveMessage(request ->
                            request.queueUrl(url).maxNumberOfMessages(10).waitTimeSeconds(1))
                    .messages();
            for (Message message : messages) {
                seen.add(message);
                sqs.deleteMessage(request -> request.queueUrl(url).receiptHandle(message.receiptHandle()));
            }
        }
        return seen;
    }

    @Test
    void a_sent_application_reaches_the_queue_and_the_applicants_inbox() {
        Browser browser = signedInAsApplicant(TestKeycloak.APPLICANT);
        get(browser, "/me"); // sets the CSRF cookie
        String values = "{\"vin\":\"WVWZZZ1KZAW000002\",\"plate\":\"B 123 ABC\",\"sold-on\":\""
                + LocalDate.ofInstant(CLOCK.instant(), ZoneId.of("Europe/Bucharest"))
                + "\",\"price\":9000}";
        var sent = browser.postMultipart(
                api() + "/applications",
                Map.of(
                        "X-XSRF-TOKEN",
                        browser.cookie("XSRF-TOKEN").orElseThrow(),
                        "Idempotency-Key",
                        UUID.randomUUID().toString()),
                List.of(
                        new Browser.Part(
                                "application",
                                "blob",
                                "application/json",
                                ("{\"caseTypeId\":\"car-sale\",\"version\":2,\"values\":" + values + "}")
                                        .getBytes(StandardCharsets.UTF_8)),
                        new Browser.Part("document:id-card", "id.png", "image/png", PNG),
                        new Browser.Part("document:sale-contract", "c.pdf", "application/pdf", PDF),
                        new Browser.Part("document:tax-certificate", "t.pdf", "application/pdf", PDF)));
        assertThat(sent.statusCode()).as(sent.body()).isEqualTo(201);
        String id = JSON.readTree(sent.body()).path("id").asString();

        sendEverythingDue();

        List<Message> messages = queueMessagesUntil(id);
        // The message is the payload: the application's id, nothing more (ADR 0028).
        assertThat(messages)
                .extracting(message -> JSON.readTree(message.body()))
                .contains(JSON.readTree("{\"applicationId\":\"" + id + "\"}"));

        Email email = EMAILS.sent().stream()
                .filter(e -> e.text().contains(id))
                .findFirst()
                .orElseThrow();
        assertThat(email.to()).isEqualTo(TestKeycloak.APPLICANT);
        assertThat(email.subject()).isEqualTo("We received your application: Sell a car");
        // Nothing from the form or the documents (ADR 0010).
        assertThat(email.text()).doesNotContain("WVWZZZ1KZAW000002", "B 123 ABC", "9000");

        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE payload->>'applicationId' = ? AND sent_at IS NOT NULL")
                        .param(id)
                        .query(Integer.class)
                        .single())
                .isEqualTo(2);
    }

    @Test
    void a_failed_email_waits_longer_each_time_then_goes() {
        sendEverythingDue(); // other tests' rows, so this one is in the next batch
        String to = "retry-" + System.nanoTime() + "@example.test";
        long id = outbox.save(OutboxRow.due(
                        OutboxRow.RECEIVED_EMAIL,
                        new Jsonb(
                                "{\"applicationId\":\"a-ref\",\"to\":\"" + to + "\",\"caseTypeTitle\":\"Sell a car\"}"),
                        CLOCK.instant()))
                .id();
        EMAILS.failing(true);

        relay.sendDue();
        assertThat(row(id)).containsEntry("attempts", 1).containsEntry("sent_at", null);
        assertThat((String) row(id).get("last_error")).contains("the relay is away");

        relay.sendDue(); // not due again yet: no second try
        assertThat(row(id)).containsEntry("attempts", 1);

        CLOCK.advance(Duration.ofSeconds(10)); // the first wait
        relay.sendDue();
        assertThat(row(id)).containsEntry("attempts", 2);

        CLOCK.advance(Duration.ofSeconds(10)); // the second wait is twice as long
        relay.sendDue();
        assertThat(row(id)).containsEntry("attempts", 2);

        EMAILS.failing(false);
        CLOCK.advance(Duration.ofSeconds(10));
        relay.sendDue();
        assertThat(row(id).get("sent_at")).isNotNull();
        assertThat(row(id)).containsEntry("attempts", 3).containsEntry("last_error", null);
        assertThat(EMAILS.sent()).extracting(Email::to).containsOnlyOnce(to);
    }
}
