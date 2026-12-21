package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import lab.aidocuments.app.Browser.Part;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sending an application, end to end (ADR 0027, 0028): a real sign-in, the car-sale case type, the
 * files in LocalStack's S3, the rows in Postgres. Every response is checked against the contract.
 */
class ApplicationsApiTest extends ApiTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    // Synthetic files: a PDF and a JPEG are recognised by their first bytes, nothing more.
    private static final byte[] PDF = "%PDF-1.7\n1 0 obj << >> endobj\n%%EOF\n".getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F'
    };

    @Autowired
    private S3Client s3;

    @Autowired
    private JdbcClient jdbc;

    private static String yesterday() {
        return LocalDate.ofInstant(clock().instant(), ZoneId.of("Europe/Bucharest"))
                .minusDays(1)
                .toString();
    }

    private static String form(String values) {
        return "{\"caseTypeId\":\"car-sale\",\"version\":2,\"values\":" + values + "}";
    }

    private static String validValues() {
        return "{\"vin\":\"WVWZZZ1KZAW000001\",\"plate\":\"CJ 07 XYZ\",\"sold-on\":\"" + yesterday()
                + "\",\"price\":25000}";
    }

    private static Part application(String json) {
        return new Part("application", "blob", "application/json", json.getBytes(StandardCharsets.UTF_8));
    }

    private static Part document(String id, String filename, String type, byte[] content) {
        return new Part("document:" + id, filename, type, content);
    }

    private static List<Part> validParts() {
        return List.of(
                application(form(validValues())),
                document("id-card", "id.jpg", "image/jpeg", JPEG),
                document("sale-contract", "contract.pdf", "application/pdf", PDF),
                document("tax-certificate", "certificate.pdf", "application/pdf", PDF));
    }

    private HttpResponse<String> send(Browser browser, List<Part> parts) {
        return send(browser, UUID.randomUUID().toString(), parts);
    }

    /** As the form sends: the CSRF token, and the key it made when it opened (ADR 0031). */
    private HttpResponse<String> send(Browser browser, String idempotencyKey, List<Part> parts) {
        String token = browser.cookie("XSRF-TOKEN").orElse("");
        return ApiContract.check(
                "POST",
                browser.postMultipart(
                        api() + "/applications",
                        Map.of("X-XSRF-TOKEN", token, "Idempotency-Key", idempotencyKey),
                        parts));
    }

    /** A signed-in applicant's browser, with the CSRF cookie a first GET sets. */
    private Browser applicant(String username) {
        Browser browser = signedInAsApplicant(username);
        get(browser, "/me");
        return browser;
    }

    private int count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Integer.class).single();
    }

    @Test
    void an_applicant_sends_an_application_and_reads_it_back() {
        Browser browser = applicant(TestKeycloak.APPLICANT);
        int outboxBefore = count("outbox");

        HttpResponse<String> sent = send(browser, validParts());

        assertThat(sent.statusCode()).as(sent.body()).isEqualTo(201);
        JsonNode application = JSON.readTree(sent.body());
        String id = application.path("id").asString();
        assertThat(sent.headers().firstValue("Location")).hasValue("/applications/" + id);
        assertThat(application.path("status").asString()).isEqualTo("received");
        assertThat(application.path("caseType").path("title").asString()).isEqualTo("Sell a car");
        assertThat(application.path("values").path("price").asInt()).isEqualTo(25000);
        assertThat(application.path("documents"))
                .extracting(document -> document.path("id").asString() + " "
                        + document.path("contentType").asString())
                .containsExactly(
                        "id-card image/jpeg", "sale-contract application/pdf", "tax-certificate application/pdf");

        HttpResponse<String> read = get(browser, "/applications/" + id);
        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(JSON.readTree(read.body())).isEqualTo(application);

        // Newest first: another one, a minute later, comes before it.
        CLOCK.advance(Duration.ofMinutes(1));
        String later =
                JSON.readTree(send(browser, validParts()).body()).path("id").asString();
        HttpResponse<String> list = get(browser, "/applications");
        assertThat(JSON.readTree(list.body()))
                .extracting(summary -> summary.path("id").asString())
                .containsSubsequence(later, id)
                .startsWith(later);

        // For each: one message for the agent, one email, written with the application (ADR 0028).
        assertThat(count("outbox")).isEqualTo(outboxBefore + 4);
    }

    @Test
    void the_files_are_in_the_encrypted_bucket_under_keys_without_names() {
        Browser browser = applicant(TestKeycloak.APPLICANT);
        String id = JSON.readTree(send(browser, validParts()).body()).path("id").asString();

        List<Map<String, Object>> rows = jdbc.sql("SELECT document_id, s3_key, size_bytes FROM application_documents"
                        + " WHERE application_id = ?::uuid ORDER BY document_id")
                .param(id)
                .query()
                .listOfRows();
        assertThat(rows).hasSize(3);
        Map<String, Object> contract = rows.get(1);
        String key = (String) contract.get("s3_key");
        assertThat(key).startsWith("applications/" + id + "/sale-contract/").doesNotContain("contract.pdf");

        HeadObjectResponse head = s3.headObject(
                HeadObjectRequest.builder().bucket("documents").key(key).build());
        assertThat(head.serverSideEncryption()).isEqualTo(ServerSideEncryption.AWS_KMS);
        assertThat(head.contentType()).isEqualTo("application/pdf");
        byte[] stored = s3.getObjectAsBytes(
                        GetObjectRequest.builder().bucket("documents").key(key).build())
                .asByteArray();
        assertThat(stored).isEqualTo(PDF);
    }

    @Test
    void every_problem_is_listed_and_nothing_is_stored() {
        Browser browser = applicant(TestKeycloak.APPLICANT);
        int before = count("applications");
        String values = "{\"vin\":\"WVWZZZ1KZAW00000O\",\"sold-on\":\"" + yesterday() + "\",\"price\":0}";

        HttpResponse<String> sent = send(
                browser,
                List.of(
                        application(form(values)),
                        // A PDF named and typed as a JPEG is still judged by its bytes: accepted here...
                        document("id-card", "id.jpg", "image/jpeg", PDF),
                        // ...but text named .pdf is not a PDF.
                        document(
                                "sale-contract",
                                "contract.pdf",
                                "application/pdf",
                                "not a pdf".getBytes(StandardCharsets.UTF_8)),
                        document("tax-certificate", "certificate.pdf", "application/pdf", PDF)));

        assertThat(sent.statusCode()).isEqualTo(400);
        assertThat(sent.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        List<String> problems = new ArrayList<>();
        JSON.readTree(sent.body())
                .path("problems")
                .forEach(problem -> problems.add(problem.path("at").asString()));
        assertThat(problems)
                .containsExactlyInAnyOrder("values.vin", "values.plate", "values.price", "documents.sale-contract");
        assertThat(count("applications")).isEqualTo(before);
    }

    @Test
    void a_missing_document_and_an_unknown_part_are_problems_too() {
        Browser browser = applicant(TestKeycloak.APPLICANT);

        HttpResponse<String> sent = send(
                browser,
                List.of(
                        application(form(validValues())),
                        document("id-card", "id.jpg", "image/jpeg", JPEG),
                        new Part("photo", "me.jpg", "image/jpeg", JPEG)));

        assertThat(sent.statusCode()).isEqualTo(400);
        assertThat(sent.body()).contains("documents.sale-contract", "Unexpected part \\\"photo\\\"");
    }

    @Test
    void a_file_past_the_apis_own_ceiling_is_refused_whole() {
        Browser browser = applicant(TestKeycloak.APPLICANT);
        byte[] huge = new byte[27 * 1024 * 1024]; // over the 26 MB ceiling, whatever the case type says
        System.arraycopy(PDF, 0, huge, 0, PDF.length);

        HttpResponse<String> sent = send(
                browser,
                List.of(
                        application(form(validValues())),
                        document("id-card", "id.jpg", "image/jpeg", JPEG),
                        document("sale-contract", "contract.pdf", "application/pdf", huge)));

        assertThat(sent.statusCode()).isEqualTo(413);
    }

    @Test
    void sending_again_with_the_same_key_answers_with_the_saved_application() {
        Browser browser = applicant(TestKeycloak.APPLICANT);
        String key = UUID.randomUUID().toString();
        HttpResponse<String> first = send(browser, key, validParts());
        int applications = count("applications");
        int documents = count("application_documents");
        int outboxRows = count("outbox");

        // Even with other content: the key says it's the same send.
        HttpResponse<String> again = send(browser, key, List.of(application("{not json")));

        assertThat(again.statusCode()).isEqualTo(201);
        assertThat(again.headers().firstValue("Location"))
                .isEqualTo(first.headers().firstValue("Location"));
        assertThat(JSON.readTree(again.body())).isEqualTo(JSON.readTree(first.body()));
        assertThat(count("applications")).isEqualTo(applications);
        assertThat(count("application_documents")).isEqualTo(documents);
        assertThat(count("outbox")).isEqualTo(outboxRows); // no second email
        String id = JSON.readTree(first.body()).path("id").asString();
        assertThat(s3.listObjectsV2(request -> request.bucket("documents").prefix("applications/" + id + "/"))
                        .keyCount())
                .isEqualTo(3);
    }

    @Test
    void two_copies_sent_at_once_make_one_application() {
        Browser browser = applicant(TestKeycloak.APPLICANT);
        String key = UUID.randomUUID().toString();
        int applications = count("applications");

        List<CompletableFuture<HttpResponse<String>>> copies = List.of(
                CompletableFuture.supplyAsync(() -> send(browser, key, validParts())),
                CompletableFuture.supplyAsync(() -> send(browser, key, validParts())));

        assertThat(copies).extracting(copy -> copy.join().statusCode()).containsExactly(201, 201);
        List<String> ids = copies.stream()
                .map(copy -> JSON.readTree(copy.join().body()).path("id").asString())
                .toList();
        assertThat(ids.get(1)).isEqualTo(ids.get(0));
        assertThat(count("applications")).isEqualTo(applications + 1);
    }

    @Test
    void the_same_key_from_another_applicant_is_their_own_send() {
        String key = UUID.randomUUID().toString();
        String mine = JSON.readTree(send(applicant(TestKeycloak.APPLICANT), key, validParts())
                        .body())
                .path("id")
                .asString();

        HttpResponse<String> theirs = send(applicant(TestKeycloak.newApplicant()), key, validParts());

        assertThat(theirs.statusCode()).isEqualTo(201);
        assertThat(JSON.readTree(theirs.body()).path("id").asString()).isNotEqualTo(mine);
    }

    @Test
    void a_send_without_a_usable_key_is_a_problem() {
        Browser browser = applicant(TestKeycloak.APPLICANT);
        String token = browser.cookie("XSRF-TOKEN").orElseThrow();

        HttpResponse<String> without = ApiContract.check(
                "POST", browser.postMultipart(api() + "/applications", Map.of("X-XSRF-TOKEN", token), validParts()));
        HttpResponse<String> shortForm = send(browser, "1-2-3-4-5", validParts());

        assertThat(without.statusCode()).isEqualTo(400);
        assertThat(without.body()).contains("Idempotency-Key");
        assertThat(shortForm.statusCode()).isEqualTo(400);
    }

    @Test
    void a_form_from_an_older_version_is_a_conflict() {
        // Version 1 is still published and loaded, but new applications use the latest (version 2).
        Browser browser = applicant(TestKeycloak.APPLICANT);
        List<Part> parts = new ArrayList<>(validParts());
        parts.set(0, application("{\"caseTypeId\":\"car-sale\",\"version\":1,\"values\":" + validValues() + "}"));

        assertThat(send(browser, parts).statusCode()).isEqualTo(409);
    }

    @Test
    void an_unreadable_application_part_is_a_problem() {
        Browser browser = applicant(TestKeycloak.APPLICANT);

        HttpResponse<String> sent = send(browser, List.of(application("{not json")));

        assertThat(sent.statusCode()).isEqualTo(400);
        assertThat(sent.body()).contains("isn't valid JSON");
    }

    @Test
    void a_rejected_application_says_why_and_one_with_an_admin_says_nothing_more() {
        Browser browser = applicant(TestKeycloak.APPLICANT);
        String rejected =
                JSON.readTree(send(browser, validParts()).body()).path("id").asString();
        String withAdmin =
                JSON.readTree(send(browser, validParts()).body()).path("id").asString();
        // The account's verified address is kept for the decision emails (V7).
        assertThat(jdbc.sql("SELECT applicant_email FROM applications WHERE id = ?::uuid")
                        .param(rejected)
                        .query(String.class)
                        .single())
                .contains("@");
        decided(rejected, "rejected", "[\"The price you typed is not the one in the contract.\"]");
        decided(withAdmin, "with-admin", "[]");

        JsonNode rejectedRead =
                JSON.readTree(get(browser, "/applications/" + rejected).body());
        JsonNode withAdminRead =
                JSON.readTree(get(browser, "/applications/" + withAdmin).body());

        assertThat(rejectedRead.path("status").asString()).isEqualTo("rejected");
        assertThat(rejectedRead.path("reasons"))
                .extracting(JsonNode::asString)
                .containsExactly("The price you typed is not the one in the contract.");
        assertThat(withAdminRead.path("status").asString()).isEqualTo("with-admin");
        assertThat(withAdminRead.has("reasons")).isFalse();
        assertThat(JSON.readTree(get(browser, "/applications").body()))
                .extracting(summary -> summary.path("status").asString())
                .contains("rejected", "with-admin");
    }

    /** As the worker leaves it: the decision saved and the status moved (ADR 0041). */
    private void decided(String id, String outcome, String reasons) {
        jdbc.sql("""
                        INSERT INTO decisions (application_id, outcome, case_type_id, case_type_version, reasons,
                            escalations, decided_at)
                        SELECT id, ?, case_type_id, case_type_version, ?::jsonb, '[]'::jsonb, now()
                        FROM applications WHERE id = ?::uuid""").params(outcome, reasons, id).update();
        jdbc.sql("UPDATE applications SET status = ? WHERE id = ?::uuid")
                .params(outcome, id)
                .update();
    }

    @Test
    void an_applicant_never_sees_someone_elses_application() {
        String id = JSON.readTree(
                        send(applicant(TestKeycloak.APPLICANT), validParts()).body())
                .path("id")
                .asString();
        Browser other = applicant(TestKeycloak.newApplicant());

        assertThat(get(other, "/applications/" + id).statusCode()).isEqualTo(404);
        assertThat(JSON.readTree(get(other, "/applications").body())).isEmpty();
    }

    @Test
    void only_signed_in_applicants_with_the_csrf_token_may_send() {
        Browser signedOut = new Browser();
        assertThat(signedOut.get(api() + "/applications").statusCode()).isEqualTo(401);

        Browser admin = signedIn("admins");
        assertThat(get(admin, "/applications").statusCode()).isEqualTo(403);

        Browser applicant = applicant(TestKeycloak.APPLICANT);
        HttpResponse<String> withoutToken =
                ApiContract.check("POST", applicant.postMultipart(api() + "/applications", Map.of(), validParts()));
        assertThat(withoutToken.statusCode()).isEqualTo(403);
    }
}
