package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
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
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.sqs.SqsClient;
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

    private DecidedApplications sent;

    @BeforeEach
    void emptyQueues() {
        sent = new DecidedApplications(jdbc, s3, sqs, worker);
        sent.drain("applications");
        sent.drain("applications-dlq");
        TestGateway.reset();
        EMAILS.failing(false);
    }

    @AfterEach
    void gatewayWorksAgain() {
        TestGateway.reset();
    }

    @Test
    void a_good_application_is_accepted_with_its_whole_history_and_an_email() throws InterruptedException {
        TestGateway.reads(DecidedApplications.goodReadings());
        TestGateway.answers(DecidedApplications.ALL_YES);
        String to = "accepted-" + UUID.randomUUID() + "@example.test";
        UUID id = sent.send(DecidedApplications.GOOD_FORM, to);

        sent.decideUntil(id, "accepted");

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
        assertThat((String) cnpValid.get("detail")).doesNotContain(DecidedApplications.CNP);
        byte[] stored = (byte[]) cnpValid.get("sealed");
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain(DecidedApplications.CNP);
        JsonNode secret = JSON.readTree(codec.open(stored, id, "audit/1"));
        assertThat(secret.path("values").get(0).asString()).isEqualTo(DecidedApplications.CNP);

        Email email = sendUntilEmailed(to);
        assertThat(email.subject()).isEqualTo("Your application was accepted: Sell a car");
        assertThat(email.text()).contains(id.toString()).doesNotContain(DecidedApplications.CNP);
    }

    @Test
    void a_price_that_differs_is_rejected_and_the_email_gives_the_reason() throws InterruptedException {
        TestGateway.reads(DecidedApplications.goodReadings());
        TestGateway.answers(DecidedApplications.ALL_YES);
        String to = "rejected-" + UUID.randomUUID() + "@example.test";
        UUID id = sent.send(DecidedApplications.GOOD_FORM.replace("36300", "38300"), to);

        sent.decideUntil(id, "rejected");

        assertThat(reasons(id)).isEqualTo("[\"The price you typed is not the one in the contract.\"]");
        Email email = sendUntilEmailed(to);
        assertThat(email.subject()).isEqualTo("Your application was not accepted: Sell a car");
        assertThat(email.text()).contains("- The price you typed is not the one in the contract.");
    }

    @Test
    void a_contract_the_model_doubts_goes_to_an_admin_without_an_email() throws InterruptedException {
        TestGateway.reads(DecidedApplications.goodReadings());
        Map<String, String> answers = new HashMap<>(DecidedApplications.ALL_YES);
        answers.remove("signed-by-both"); // answered unsure
        TestGateway.answers(answers);
        String to = "admin-" + UUID.randomUUID() + "@example.test";
        UUID id = sent.send(DecidedApplications.GOOD_FORM, to);

        sent.decideUntil(id, "with-admin");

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
        TestGateway.reads(DecidedApplications.goodReadings());
        TestGateway.answers(DecidedApplications.ALL_YES);
        UUID id = sent.send(DecidedApplications.GOOD_FORM, "again-" + UUID.randomUUID() + "@example.test");
        sent.decideUntil(id, "accepted");
        int asked = TestGateway.requests().size();

        sent.queue(id); // the outbox may send a message twice (ADR 0028)
        worker.readWaiting();
        worker.readWaiting();

        assertThat(TestGateway.requests()).hasSize(asked);
        assertThat(steps(id)).hasSize(20);
        assertThat(sent.queued("applications")).isEmpty();
    }

    @Test
    void a_gateway_that_fails_to_check_leaves_it_checking_until_it_answers() throws InterruptedException {
        TestGateway.reads(DecidedApplications.goodReadings());
        TestGateway.answers(DecidedApplications.ALL_YES);
        TestGateway.checksFail(503);
        UUID id = sent.send(DecidedApplications.GOOD_FORM, "retry-" + UUID.randomUUID() + "@example.test");

        for (int look = 0; look < 10 && !sent.status(id).equals("checking"); look++) {
            worker.readWaiting();
        }
        assertThat(sent.status(id)).isEqualTo("checking");
        assertThat(countReadings(id)).isEqualTo(3); // read once, and kept
        assertThat(steps(id)).isEmpty();

        TestGateway.checksFail(0); // the gateway is back: the message comes back after 1 s
        sent.decideUntil(id, "accepted");
        assertThat(TestGateway.requests("/read")).hasSize(3);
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
}
