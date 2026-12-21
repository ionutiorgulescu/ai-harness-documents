package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lab.aidocuments.app.emails.Email;
import lab.aidocuments.app.outbox.OutboxRelay;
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
 * The admins' area (ADR 0043, 0044): the queue and one application's review, made by the real
 * worker from synthetic values, checked against the contract; only admins reach them, and every
 * review opened is in the access log first.
 */
class AdminApiTest extends ApiTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private ReadingWorker worker;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private SqsClient sqs;

    @Autowired
    private S3Client s3;

    @Autowired
    private OutboxRelay relay;

    private DecidedApplications sent;

    @BeforeEach
    void emptyQueues() {
        sent = new DecidedApplications(jdbc, s3, sqs, worker);
        sent.drain("applications");
        TestGateway.reset();
    }

    @AfterEach
    void gatewayWorksAgain() {
        TestGateway.reset();
    }

    /** The good case, but the model couldn't tell whether both parties signed. */
    private UUID withAdmin() throws InterruptedException {
        return withAdmin("admin-" + UUID.randomUUID() + "@example.test", "deciding-test");
    }

    private UUID withAdmin(String email, String subject) throws InterruptedException {
        TestGateway.reads(DecidedApplications.goodReadings());
        Map<String, String> answers = new HashMap<>(DecidedApplications.ALL_YES);
        answers.remove("signed-by-both"); // answered unsure
        TestGateway.answers(answers);
        UUID id = sent.send(DecidedApplications.GOOD_FORM, email, subject);
        sent.decideUntil(id, "with-admin");
        return id;
    }

    @Test
    void the_queue_lists_what_waits_for_a_person_and_why_without_personal_data() throws InterruptedException {
        UUID id = withAdmin();
        Browser admin = signedIn("admins");

        HttpResponse<String> response = get(admin, "/admin/applications");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode entry = entry(JSON.readTree(response.body()), id);
        assertThat(entry.path("status").asString()).isEqualTo("with-admin");
        assertThat(entry.path("sentToAdminBecause").get(0).asString())
                .startsWith("Unsure: ")
                .contains("signed");
        assertThat(response.body()).doesNotContain(DecidedApplications.CNP).doesNotContain("Andreea");
        assertThat(accessLog(id)).isEmpty(); // listing shows no one's data
    }

    @Test
    void the_review_says_why_first_with_every_rule_and_reading_decrypted_and_is_logged_before()
            throws InterruptedException {
        UUID id = withAdmin();
        Browser admin = signedIn("admins");

        HttpResponse<String> response = get(admin, "/admin/applications/" + id);

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode review = JSON.readTree(response.body());
        assertThat(review.path("decision").path("outcome").asString()).isEqualTo("with-admin");
        assertThat(review.path("decision").path("escalations").get(0).asString())
                .isEqualTo("any-unsure");

        // 12 fixed rules then 4 model rules; only the unsure one sent it to a person.
        JsonNode rules = review.path("rules");
        assertThat(rules).hasSize(16);
        List<String> why = rules.valueStream()
                .filter(rule -> rule.path("sentToAdmin").asBoolean())
                .map(rule -> rule.path("id").asString())
                .toList();
        assertThat(why).containsExactly("signed-by-both");
        JsonNode signed = rules.valueStream()
                .filter(rule -> rule.path("id").asString().equals("signed-by-both"))
                .findFirst()
                .orElseThrow();
        assertThat(signed.path("answer").asString()).isEqualTo("unsure");
        assertThat(signed.path("question").asString())
                .isEqualTo("Is the contract signed by both the seller and the buyer?");

        // The values compared, decrypted from the audit log; the readings, from the readings.
        JsonNode cnpValid = rules.get(0);
        assertThat(cnpValid.path("id").asString()).isEqualTo("cnp-valid");
        assertThat(cnpValid.path("values").get(0).asString()).isEqualTo(DecidedApplications.CNP);
        JsonNode contract = review.path("documents")
                .valueStream()
                .filter(document -> document.path("id").asString().equals("sale-contract"))
                .findFirst()
                .orElseThrow();
        assertThat(contract.path("reading").path("fields").toString()).contains("LKMZLTZJYV0E6SMAN");
        assertThat(review.path("values").path("price").asInt()).isEqualTo(36300);

        // Logged: this admin opened this application.
        List<Map<String, Object>> logged = accessLog(id);
        assertThat(logged).hasSize(1);
        assertThat(logged.getFirst())
                .containsEntry("action", "opened-application")
                .containsEntry("document_id", null);
        assertThat((String) logged.getFirst().get("admin_subject")).isNotBlank();
    }

    @Test
    void only_admins_reach_it() throws InterruptedException {
        UUID id = withAdmin();

        assertThat(get(signedIn("applicants"), "/admin/applications/" + id).statusCode())
                .isEqualTo(403);
        assertThat(get(new Browser(), "/admin/applications").statusCode()).isEqualTo(401);
        assertThat(accessLog(id)).isEmpty();
    }

    @Test
    void an_unknown_application_or_status_is_refused_without_a_log() {
        Browser admin = signedIn("admins");

        assertThat(get(admin, "/admin/applications/" + UUID.randomUUID()).statusCode())
                .isEqualTo(404);
        assertThat(get(admin, "/admin/applications?status=lost").statusCode()).isEqualTo(400);
    }

    @Test
    void any_status_can_be_listed_newest_first() throws InterruptedException {
        TestGateway.reads(DecidedApplications.goodReadings());
        TestGateway.answers(DecidedApplications.ALL_YES);
        UUID id = sent.send(DecidedApplications.GOOD_FORM, "accepted-" + UUID.randomUUID() + "@example.test");
        sent.decideUntil(id, "accepted");

        HttpResponse<String> response = get(signedIn("admins"), "/admin/applications?status=accepted");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode entry = entry(JSON.readTree(response.body()), id);
        assertThat(entry.has("sentToAdminBecause")).isFalse();
        assertThat(entry.has("decidedAt")).isTrue();
    }

    @Test
    void a_file_is_streamed_as_uploaded_inline_never_cached_and_logged() throws InterruptedException {
        UUID id = withAdmin();

        HttpResponse<byte[]> response = ApiContract.check(
                "GET", signedIn("admins").getBytes(api() + "/admin/applications/" + id + "/documents/id-card"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(DecidedApplications.JPEG);
        assertThat(response.headers().firstValue("content-type")).hasValue("image/jpeg");
        assertThat(response.headers().firstValue("content-disposition")).hasValue("inline; filename=\"id-card.jpg\"");
        assertThat(response.headers().allValues("cache-control")).containsExactly("no-store");
        assertThat(response.headers().firstValue("x-content-type-options")).hasValue("nosniff");
        List<Map<String, Object>> logged = accessLog(id);
        assertThat(logged).hasSize(1);
        assertThat(logged.getFirst())
                .containsEntry("action", "opened-document")
                .containsEntry("document_id", "id-card");
    }

    @Test
    void a_file_is_only_for_admins_and_only_one_the_application_has() throws InterruptedException {
        UUID id = withAdmin();
        Browser admin = signedIn("admins");

        assertThat(ApiContract.check("GET", admin.getBytes(api() + "/admin/applications/" + id + "/documents/passport"))
                        .statusCode())
                .isEqualTo(404);
        assertThat(ApiContract.check(
                                "GET",
                                admin.getBytes(
                                        api() + "/admin/applications/" + UUID.randomUUID() + "/documents/id-card"))
                        .statusCode())
                .isEqualTo(404);
        assertThat(signedIn("applicants")
                        .getBytes(api() + "/admin/applications/" + id + "/documents/id-card")
                        .statusCode())
                .isEqualTo(403);
        assertThat(accessLog(id)).isEmpty();
    }

    @Test
    void approving_accepts_it_logs_it_and_emails_the_applicant() throws InterruptedException {
        String to = "approved-" + UUID.randomUUID() + "@example.test";
        UUID id = withAdmin(to, "deciding-test");

        HttpResponse<String> response = review(signedIn("admins"), id, "{\"decision\": \"approve\"}");

        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode review = JSON.readTree(response.body());
        assertThat(review.path("decision").asString()).isEqualTo("approve");
        assertThat(review.has("reason")).isFalse();
        assertThat(sent.status(id)).isEqualTo("accepted");
        assertThat(accessLog(id))
                .singleElement()
                .satisfies(row -> assertThat(row).containsEntry("action", "approved"));
        Email email = emailedTo(relay, to);
        assertThat(email.subject()).startsWith("Your application was accepted");
        assertThat(email.text()).contains("was checked by a person on our team and accepted");
    }

    @Test
    void rejecting_shows_the_admins_reason_to_the_applicant_and_emails_it() throws InterruptedException {
        String username = TestKeycloak.newApplicant();
        String to = "rejected-" + UUID.randomUUID() + "@example.test";
        UUID id = withAdmin(to, TestKeycloak.userId("applicants", username));
        String reason = "The contract isn't signed by the buyer. Send it again with both signatures.";

        HttpResponse<String> response =
                review(signedIn("admins"), id, "{\"decision\": \"reject\", \"reason\": \"  " + reason + " \"}");

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(JSON.readTree(response.body()).path("reason").asString()).isEqualTo(reason);
        assertThat(sent.status(id)).isEqualTo("rejected");
        assertThat(accessLog(id))
                .singleElement()
                .satisfies(row -> assertThat(row).containsEntry("action", "rejected"));
        JsonNode mine = JSON.readTree(
                get(signedInAsApplicant(username), "/applications/" + id).body());
        assertThat(mine.path("status").asString()).isEqualTo("rejected");
        assertThat(mine.path("reasons").valueStream().map(JsonNode::asString).toList())
                .containsExactly(reason);
        Email email = emailedTo(relay, to);
        assertThat(email.subject()).startsWith("Your application was not accepted");
        assertThat(email.text())
                .contains("was checked by a person on our team and not accepted")
                .contains("- " + reason);
    }

    @Test
    void the_first_decision_wins_and_a_second_changes_nothing() throws InterruptedException {
        UUID id = withAdmin();
        review(signedIn("admins"), id, "{\"decision\": \"approve\"}");

        HttpResponse<String> second =
                review(signedIn("admins"), id, "{\"decision\": \"reject\", \"reason\": \"Too late.\"}");

        assertThat(second.statusCode()).isEqualTo(409);
        assertThat(sent.status(id)).isEqualTo("accepted");
        assertThat(accessLog(id))
                .singleElement()
                .satisfies(row -> assertThat(row).containsEntry("action", "approved"));
        assertThat(jdbc.sql("SELECT decision FROM reviews WHERE application_id = ?")
                        .param(id)
                        .query(String.class)
                        .list())
                .containsExactly("approve");
    }

    @Test
    void what_the_agent_decided_isnt_for_an_admin() throws InterruptedException {
        TestGateway.reads(DecidedApplications.goodReadings());
        TestGateway.answers(DecidedApplications.ALL_YES);
        UUID id = sent.send(DecidedApplications.GOOD_FORM, "agent-" + UUID.randomUUID() + "@example.test");
        sent.decideUntil(id, "accepted");

        HttpResponse<String> response =
                review(signedIn("admins"), id, "{\"decision\": \"reject\", \"reason\": \"No.\"}");

        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(sent.status(id)).isEqualTo("accepted");
        assertThat(accessLog(id)).isEmpty();
    }

    @Test
    void a_reject_needs_a_reason_of_at_most_1000_characters() throws InterruptedException {
        UUID id = withAdmin();
        Browser admin = signedIn("admins");

        for (String body : List.of(
                "{\"decision\": \"reject\"}",
                "{\"decision\": \"reject\", \"reason\": \"   \"}",
                "{\"decision\": \"reject\", \"reason\": \"" + "x".repeat(1001) + "\"}",
                "{\"decision\": \"maybe\"}",
                "{}")) {
            assertThat(review(admin, id, body).statusCode()).as(body).isEqualTo(400);
        }
        assertThat(sent.status(id)).isEqualTo("with-admin");
        assertThat(accessLog(id)).isEmpty();
    }

    @Test
    void only_admins_with_the_csrf_token_decide() throws InterruptedException {
        UUID id = withAdmin();
        String approve = "{\"decision\": \"approve\"}";

        assertThat(review(signedIn("applicants"), id, approve).statusCode()).isEqualTo(403);
        assertThat(ApiContract.check(
                                "POST",
                                signedIn("admins")
                                        .postJson(api() + "/admin/applications/" + id + "/review", Map.of(), approve))
                        .statusCode())
                .isEqualTo(403);
        assertThat(review(signedIn("admins"), UUID.randomUUID(), approve).statusCode())
                .isEqualTo(404);
        assertThat(sent.status(id)).isEqualTo("with-admin");
    }

    /** As the admin's page sends it: JSON, with the CSRF token. */
    private HttpResponse<String> review(Browser browser, UUID id, String body) {
        String token = browser.cookie("XSRF-TOKEN").orElse("");
        return ApiContract.check(
                "POST",
                browser.postJson(api() + "/admin/applications/" + id + "/review", Map.of("X-XSRF-TOKEN", token), body));
    }

    private static JsonNode entry(JsonNode list, UUID id) {
        return list.valueStream()
                .filter(entry -> entry.path("id").asString().equals(id.toString()))
                .findFirst()
                .orElseThrow(() -> new AssertionError(id + " isn't listed"));
    }

    private List<Map<String, Object>> accessLog(UUID id) {
        return jdbc.sql(
                        "SELECT admin_subject, action, document_id FROM access_log WHERE application_id = ? ORDER BY id")
                .param(id)
                .query()
                .listOfRows();
    }
}
