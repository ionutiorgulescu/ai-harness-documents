package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
 * The reading worker (ADR 0036, 0037, 0038), with LocalStack's queue and bucket and the shared
 * {@link TestGateway}: an application on the queue gets one reading per document, saved encrypted;
 * a repeated message reads nothing again; a gateway that keeps failing sends the message to the
 * dead-letter queue. Its form is empty, so deciding it afterwards (DecidingTest) sends it to an
 * admin.
 */
class ReadingWorkerTest extends ApiTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String CNP = "1900101400012";
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
    private static final byte[] PDF = "%PDF-1.7\n%%EOF\n".getBytes(StandardCharsets.ISO_8859_1);
    // 22:30 UTC on the 16th is already the 17th in Bucharest: "today" in a date limit is that day.
    private static final Instant SENT_AT = Instant.parse("2026-12-16T22:30:00Z");

    @Autowired
    private ReadingWorker worker;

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
        // Other tests leave messages (the outbox sends every application they make).
        drain("applications");
        drain("applications-dlq");
        TestGateway.reset();
    }

    @AfterEach
    void gatewayWorksAgain() {
        TestGateway.reset();
    }

    @Test
    void each_document_is_read_once_and_saved_encrypted() {
        TestGateway.reads(Map.of("cnp", CNP, "full-name", "Ana Pop", "price", 25000));
        UUID id = sentApplication();

        readUntil(id, "with-admin");

        List<Map<String, Object>> readings = jdbc.sql("""
                        SELECT document_id, provider, model, fields_read, fields_not_read, fields
                        FROM readings WHERE application_id = ? ORDER BY document_id""").param(id).query().listOfRows();
        assertThat(readings)
                .extracting(row -> row.get("document_id"))
                .containsExactly("id-card", "sale-contract", "tax-certificate");
        Map<String, Object> idCard = readings.getFirst();
        assertThat(idCard).containsEntry("provider", "fake").containsEntry("fields_read", 2);

        // Encrypted: the CNP isn't in the row, and opens only as this document's reading.
        byte[] stored = (byte[]) idCard.get("fields");
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain(CNP);
        JsonNode fields = JSON.readTree(codec.open(stored, id, "id-card"));
        assertThat(fields.toString()).contains(CNP);
        assertThatThrownBy(() -> codec.open(stored, id, "tax-certificate"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("failed to decrypt");

        // Each document went once, with its own fields; "today" became the day it was sent.
        assertThat(TestGateway.requests("/read")).hasSize(3);
        TestGateway.Request contract = TestGateway.requests("/read").stream()
                .filter(request -> request.fields().stream()
                        .anyMatch(field -> field.path("id").asString().equals("signed-on")))
                .findFirst()
                .orElseThrow();
        assertThat(contract.field("signed-on").path("max").asString()).isEqualTo("2026-12-17");
        assertThat(contract.file()).isEqualTo(PDF);
        // Plain HTTP/1.1: no request offers to upgrade to HTTP/2, which the gateway can't speak.
        assertThat(TestGateway.upgrades()).isEmpty();

        assertThat(queued("applications")).isEmpty(); // the message was deleted
    }

    @Test
    void a_repeated_message_reads_nothing_again() {
        TestGateway.reads(Map.of("cnp", CNP));
        UUID id = sentApplication();
        readUntil(id, "with-admin");
        int sent = TestGateway.requests().size();

        queue(id); // the outbox may send a message twice (ADR 0028)
        worker.readWaiting();
        worker.readWaiting();

        assertThat(TestGateway.requests()).hasSize(sent);
        assertThat(jdbc.sql("SELECT count(*) FROM readings WHERE application_id = ?")
                        .param(id)
                        .query(Integer.class)
                        .single())
                .isEqualTo(3);
        assertThat(queued("applications")).isEmpty();
    }

    @Test
    void a_gateway_that_keeps_failing_sends_the_message_to_the_dead_letter_queue() throws InterruptedException {
        TestGateway.fails(503);
        UUID id = sentApplication();

        // Each look takes the message again once its visibility timeout (1 s in tests) is over;
        // after the fifth, SQS moves it to the dead-letter queue instead.
        List<Message> dead = List.of();
        for (int look = 0; look < 15 && dead.isEmpty(); look++) {
            worker.readWaiting();
            Thread.sleep(1_100);
            dead = queued("applications-dlq").stream()
                    .filter(message -> message.body().contains(id.toString()))
                    .toList();
        }

        assertThat(dead).hasSize(1);
        assertThat(status(id)).isEqualTo("reading");
        assertThat(jdbc.sql("SELECT count(*) FROM readings WHERE application_id = ?")
                        .param(id)
                        .query(Integer.class)
                        .single())
                .isZero();
    }

    /** An application of the car sale, version 2, with its three documents in S3, on the queue. */
    private UUID sentApplication() {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO applications (id, applicant_subject, case_type_id, case_type_version, status,
                            form_values, sent_at)
                        VALUES (?, 'reading-worker-test', 'car-sale', 2, 'received', '{}'::jsonb, ?)""")
                .params(id, OffsetDateTime.ofInstant(SENT_AT, ZoneOffset.UTC))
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

    private void queue(UUID applicationId) {
        sqs.sendMessage(request ->
                request.queueUrl(url("applications")).messageBody("{\"applicationId\":\"" + applicationId + "\"}"));
    }

    /** Looks until the application reaches {@code status}; others' messages may come first. */
    private void readUntil(UUID id, String wanted) {
        for (int look = 0; look < 10 && !status(id).equals(wanted); look++) {
            worker.readWaiting();
        }
        assertThat(status(id)).isEqualTo(wanted);
    }

    private String status(UUID id) {
        return jdbc.sql("SELECT status FROM applications WHERE id = ?")
                .param(id)
                .query(String.class)
                .single();
    }

    /** The messages on a queue now, taken and deleted. */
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
