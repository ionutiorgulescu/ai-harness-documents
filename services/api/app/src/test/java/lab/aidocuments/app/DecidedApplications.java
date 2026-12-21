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
import lab.aidocuments.app.readings.ReadingWorker;
import org.springframework.jdbc.core.simple.JdbcClient;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;

/**
 * Car sales, version 2, sent and then read and decided by the real worker with the shared
 * {@link TestGateway}, as {@code DecidingTest} and {@code AdminApiTest} need them. The good case's
 * synthetic values; nothing real.
 */
final class DecidedApplications {

    static final String CNP = "2770203404189";
    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
    static final byte[] PDF = "%PDF-1.7\n%%EOF\n".getBytes(StandardCharsets.ISO_8859_1);
    // The 17th of December in Bucharest: "today" in the rules is the day it was sent.
    static final Instant SENT_AT = Instant.parse("2026-12-17T08:00:00Z");
    static final Map<String, String> ALL_YES = Map.of(
            "contract-complete", "yes",
            "signed-by-both", "yes",
            "id-card-front", "yes",
            "certificate-from-tax-office", "yes");
    static final String GOOD_FORM =
            "{\"vin\": \"LKMZLTZJYV0E6SMAN\", \"plate\": \"B 411 CZF\", \"sold-on\": \"2026-11-30\", \"price\": 36300}";

    private final JdbcClient jdbc;
    private final S3Client s3;
    private final SqsClient sqs;
    private final ReadingWorker worker;

    DecidedApplications(JdbcClient jdbc, S3Client s3, SqsClient sqs, ReadingWorker worker) {
        this.jdbc = jdbc;
        this.s3 = s3;
        this.sqs = sqs;
        this.worker = worker;
    }

    /** The `good` synthetic case's documents, as read. */
    static Map<String, Object> goodReadings() {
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

    /** A car sale, version 2, with its three documents in S3, on the queue. */
    UUID send(String form, String email) {
        return send(form, email, "deciding-test");
    }

    /** As {@link #send(String, String)}, from the applicant with this Keycloak user id. */
    UUID send(String form, String email, String subject) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO applications (id, applicant_subject, applicant_email, case_type_id,
                            case_type_version, status, form_values, sent_at)
                        VALUES (?, ?, ?, 'car-sale', 2, 'received', ?::jsonb, ?)""")
                .params(id, subject, email, form, OffsetDateTime.ofInstant(SENT_AT, ZoneOffset.UTC))
                .update();
        document(id, "id-card", "image/jpeg", JPEG);
        document(id, "sale-contract", "application/pdf", PDF);
        document(id, "tax-certificate", "application/pdf", PDF);
        queue(id);
        return id;
    }

    /** Looks until the application reaches {@code wanted}, for up to about 5 seconds. */
    void decideUntil(UUID id, String wanted) throws InterruptedException {
        for (int look = 0; look < 25 && !status(id).equals(wanted); look++) {
            if (worker.readWaiting() == 0) {
                Thread.sleep(200); // others' messages, or this one not yet shown again
            }
        }
        assertThat(status(id)).isEqualTo(wanted);
        assertThat(queued("applications")).noneMatch(message -> message.body().contains(id.toString()));
    }

    String status(UUID id) {
        return jdbc.sql("SELECT status FROM applications WHERE id = ?")
                .param(id)
                .query(String.class)
                .single();
    }

    void queue(UUID applicationId) {
        sqs.sendMessage(request ->
                request.queueUrl(url("applications")).messageBody("{\"applicationId\":\"" + applicationId + "\"}"));
    }

    List<Message> queued(String queue) {
        List<Message> messages = sqs.receiveMessage(request ->
                        request.queueUrl(url(queue)).maxNumberOfMessages(10).waitTimeSeconds(0))
                .messages();
        messages.forEach(message ->
                sqs.deleteMessage(request -> request.queueUrl(url(queue)).receiptHandle(message.receiptHandle())));
        return messages;
    }

    void drain(String queue) {
        for (int round = 0; round < 20 && !queued(queue).isEmpty(); round++) {
            // taken and deleted by queued()
        }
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

    private String url(String queue) {
        return sqs.getQueueUrl(request -> request.queueName(queue)).queueUrl();
    }
}
