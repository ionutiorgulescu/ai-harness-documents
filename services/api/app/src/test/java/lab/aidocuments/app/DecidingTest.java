package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lab.aidocuments.app.emails.Email;
import lab.aidocuments.app.outbox.OutboxRelay;
import lab.aidocuments.app.readings.ReadingCodec;
import lab.aidocuments.app.readings.ReadingWorker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The worker deciding (ADR 0039, 0040, 0041) a car sale, version 2, after reading it, with the
 * shared {@link TestGateway}: accepted, rejected and with an admin; the decision, its audit log,
 * the status and the email saved together; a repeated message deciding nothing again; a gateway
 * that fails leaving the application checking until it answers. Every value here is synthetic.
 */
class DecidingTest extends ApiTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String CNP = "2770203404189";
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
    private static final byte[] PDF = "%PDF-1.7\n%%EOF\n".getBytes(StandardCharsets.ISO_8859_1);
    // The 17th of December in Bucharest: "today" in the rules is the day it was sent.
    private static final Instant SENT_AT = Instant.parse("2026-12-17T08:00:00Z");
    private static final Map<String, String> ALL_YES = Map.of(
            "contract-complete", "yes",
            "signed-by-both", "yes",
            "id-card-front", "yes",
            "certificate-from-tax-office", "yes");

    @Autowired
    private ReadingWorker worker;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private ReadingCodec codec;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private SqsClient sqs;

    @Autowired
    private S3Client s3;

    @BeforeEach
    void emptyQueues() {
        drain("applications");
        drain("applications-dlq");
        TestGateway.reset();
        EMAILS.failing(false);
    }

    @AfterEach
    void gatewayWorksAgain() {
        TestGateway.reset();
    }

    /** The `good` synthetic case's documents, as read. */
    private static Map<String, Object> goodReadings() {
        Map<String, Object> values = new HashMap<>();
        values.put("full-name", "Andreea Ionescu");
        values.put("cnp", CNP);
        values.put("series", "RD");
        values.put("number", "254450");
        values.put("valid-until", "2030-12-17");
        values.put("seller-name", "Andreea Ionescu");
        values.put("seller-cnp", CNP);
        values.put("buyer-name", "Ana Cristina Șerban");
        values.put("vin", "LKMZLTZJYV0E6SMAN");
        values.put("price", 36300);
        values.put("signed-on", "2026-11-30");
        values.put("holder-name", "Andreea Ionescu");
        values.put("holder-cnp", CNP);
        values.put("issued-on", "2026-11-15");
        values.put("local-debt", 0);
        return values;
    }

    private static final String GOOD_FORM =
            "{\"vin\": \"LKMZLTZJYV0E6SMAN\", \"plate\": \"B 411 CZF\", \"sold-on\": \"2026-11-30\", \"price\": 36300}";

    @Test
    void a_good_application_is_accepted_with_its_whole_history_and_an_email() throws InterruptedException {
        TestGateway.reads(goodReadings());
        TestGateway.answers(ALL_YES);
        String to = "accepted-" + UUID.randomUUID() + "@example.test";
        UUID id = sentApplication(GOOD_FORM, to);

        decideUntil(id, "accepted");

        Map<String, Object> decision = jdbc.sql("""
                        SELECT outcome, case_type_id, case_type_version, reasons::text AS reasons,
                            escalations::text AS escalations
                        FROM decisions WHERE application_id = ?""").param(id).query().singleRow();
        assertThat(decision)
                .containsEntry("outcome", "accepted")
                .containsEntry("case_type_id", "car-sale")
                .containsEntry("case_type_version", 2)
                .containsEntry("reasons", "[]")
                .containsEntry("escalations", "[]");

        // 12 fixed rules, 3 model calls (one per document), 4 model rules, the outcome.
        List<Map<String, Object>> steps = steps(id);
        assertThat(steps).hasSize(20);
        assertThat(steps)
                .extracting(row -> row.get("kind"))
                .containsSubsequence("fixed-rule", "model-call", "model-rule", "outcome");
        assertThat(steps.getLast()).containsEntry("kind", "outcome");
        assertThat(steps)
                .filteredOn(row -> row.get("result") != null)
                .allMatch(row -> row.get("result").equals("passed"));
        assertThat(TestGateway.requests("/check")).hasSize(3);

        // The values compared are encrypted, bound to their step; the plain detail has none.
        Map<String, Object> cnpValid = steps.getFirst();
        assertThat(cnpValid).containsEntry("rule_id", "cnp-valid");
        assertThat((String) cnpValid.get("detail")).doesNotContain(CNP);
        byte[] stored = (byte[]) cnpValid.get("sealed");
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain(CNP);
        JsonNode secret = JSON.readTree(codec.open(stored, id, "audit/1"));
        assertThat(secret.path("values").get(0).asString()).isEqualTo(CNP);

        Email email = sendUntilEmailed(to);
        assertThat(email.subject()).isEqualTo("Your application was accepted: Sell a car");
        assertThat(email.text()).contains(id.toString()).doesNotContain(CNP);
    }

    @Test
    void a_price_that_differs_is_rejected_and_the_email_gives_the_reason() throws InterruptedException {
        TestGateway.reads(goodReadings());
        TestGateway.answers(ALL_YES);
        String to = "rejected-" + UUID.randomUUID() + "@example.test";
        UUID id = sentApplication(GOOD_FORM.replace("36300", "38300"), to);

        decideUntil(id, "rejected");

        assertThat(reasons(id)).isEqualTo("[\"The price you typed is not the one in the contract.\"]");
        Email email = sendUntilEmailed(to);
        assertThat(email.subject()).isEqualTo("Your application was not accepted: Sell a car");
        assertThat(email.text()).contains("- The price you typed is not the one in the contract.");
    }

    @Test
    void a_contract_the_model_doubts_goes_to_an_admin_without_an_email() throws InterruptedException {
        TestGateway.reads(goodReadings());
        Map<String, String> answers = new HashMap<>(ALL_YES);
        answers.remove("signed-by-both"); // answered unsure
        TestGateway.answers(answers);
        String to = "admin-" + UUID.randomUUID() + "@example.test";
        UUID id = sentApplication(GOOD_FORM, to);

        decideUntil(id, "with-admin");

        assertThat(jdbc.sql("SELECT escalations::text FROM decisions WHERE application_id = ?")
                        .param(id)
                        .query(String.class)
                        .single())
                .isEqualTo("[\"any-unsure\"]");
        assertThat(jdbc.sql("""
                        SELECT count(*) FROM outbox
                        WHERE kind = 'application-decided-email' AND payload ->> 'applicationId' = ?""").param(id.toString()).query(Integer.class).single())
                .isZero();
    }

    @Test
    void a_repeated_message_decides_nothing_again() throws InterruptedException {
        TestGateway.reads(goodReadings());
        TestGateway.answers(ALL_YES);
        UUID id = sentApplication(GOOD_FORM, "again-" + UUID.randomUUID() + "@example.test");
        decideUntil(id, "accepted");
        int sent = TestGateway.requests().size();

        queue(id); // the outbox may send a message twice (ADR 0028)
        worker.readWaiting();
        worker.readWaiting();

        assertThat(TestGateway.requests()).hasSize(sent);
        assertThat(steps(id)).hasSize(20);
        assertThat(queued("applications")).isEmpty();
    }

    @Test
    void a_gateway_that_fails_to_check_leaves_it_checking_until_it_answers() throws InterruptedException {
        TestGateway.reads(goodReadings());
        TestGateway.answers(ALL_YES);
        TestGateway.checksFail(503);
        UUID id = sentApplication(GOOD_FORM, "retry-" + UUID.randomUUID() + "@example.test");

        for (int look = 0; look < 10 && !status(id).equals("checking"); look++) {
            worker.readWaiting();
        }
        assertThat(status(id)).isEqualTo("checking");
        assertThat(countReadings(id)).isEqualTo(3); // read once, and kept
        assertThat(steps(id)).isEmpty();

        TestGateway.checksFail(0); // the gateway is back: the message comes back after 1 s
        decideUntil(id, "accepted");
        assertThat(TestGateway.requests("/read")).hasSize(3);
    }

    /** A car sale, version 2, with its three documents in S3, on the queue. */
    private UUID sentApplication(String form, String email) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO applications (id, applicant_subject, applicant_email, case_type_id,
                            case_type_version, status, form_values, sent_at)
                        VALUES (?, 'deciding-test', ?, 'car-sale', 2, 'received', ?::jsonb, ?)""")
                .params(id, email, form, OffsetDateTime.ofInstant(SENT_AT, ZoneOffset.UTC))
                .update();
        document(id, "id-card", "image/jpeg", JPEG);
        document(id, "sale-contract", "application/pdf", PDF);
        document(id, "tax-certificate", "application/pdf", PDF);
        queue(id);
        return id;
    }

    private void document(UUID applicationId, String documentId, String type, byte[] content) {
        String key = "applications/" + applicationId + "/" + documentId + "/" + UUID.randomUUID();
        s3.putObject(request -> request.bucket("documents").key(key).contentType(type), RequestBody.fromBytes(content));
        jdbc.sql("""
                        INSERT INTO application_documents (application_id, document_id, s3_key, content_type,
                            size_bytes, sha256)
                        VALUES (?, ?, ?, ?, ?, ?)""")
                .params(applicationId, documentId, key, type, content.length, "0".repeat(64))
                .update();
    }

    /** Looks until the application reaches {@code wanted}, for up to about 5 seconds. */
    private void decideUntil(UUID id, String wanted) throws InterruptedException {
        for (int look = 0; look < 25 && !status(id).equals(wanted); look++) {
            if (worker.readWaiting() == 0) {
                Thread.sleep(200); // others' messages, or this one not yet shown again
            }
        }
        assertThat(status(id)).isEqualTo(wanted);
        assertThat(queued("applications")).noneMatch(message -> message.body().contains(id.toString()));
    }

    private List<Map<String, Object>> steps(UUID id) {
        return jdbc.sql("""
                        SELECT step, kind, rule_id, result, detail::text AS detail, sealed
                        FROM audit_steps WHERE application_id = ? ORDER BY step""").param(id).query().listOfRows();
    }

    private String reasons(UUID id) {
        return jdbc.sql("SELECT reasons::text FROM decisions WHERE application_id = ?")
                .param(id)
                .query(String.class)
                .single();
    }

    private int countReadings(UUID id) {
        return jdbc.sql("SELECT count(*) FROM readings WHERE application_id = ?")
                .param(id)
                .query(Integer.class)
                .single();
    }

    private String status(UUID id) {
        return jdbc.sql("SELECT status FROM applications WHERE id = ?")
                .param(id)
                .query(String.class)
                .single();
    }

    /** Sends due outbox rows, a batch at a time, until the email to {@code to} has gone. */
    private Email sendUntilEmailed(String to) {
        for (int batch = 0; batch < 50; batch++) {
            var email =
                    EMAILS.sent().stream().filter(sent -> sent.to().equals(to)).findFirst();
            if (email.isPresent()) {
                return email.get();
            }
            if (relay.sendDue() == 0) {
                break;
            }
        }
        return EMAILS.sent().stream()
                .filter(sent -> sent.to().equals(to))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No email to " + to));
    }

    private void queue(UUID applicationId) {
        sqs.sendMessage(request ->
                request.queueUrl(url("applications")).messageBody("{\"applicationId\":\"" + applicationId + "\"}"));
    }

    private List<Message> queued(String queue) {
        List<Message> messages = sqs.receiveMessage(request ->
                        request.queueUrl(url(queue)).maxNumberOfMessages(10).waitTimeSeconds(0))
                .messages();
        messages.forEach(message ->
                sqs.deleteMessage(request -> request.queueUrl(url(queue)).receiptHandle(message.receiptHandle())));
        return messages;
    }

    private void drain(String queue) {
        for (int round = 0; round < 20 && !queued(queue).isEmpty(); round++) {
            // taken and deleted by queued()
        }
    }

    private String url(String queue) {
        return sqs.getQueueUrl(request -> request.queueName(queue)).queueUrl();
    }
}
