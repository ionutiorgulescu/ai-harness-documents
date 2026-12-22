package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
 * What an applicant sees of their application (ADR 0045, 0046): its timeline at each stage, built
 * from what the real worker and an admin stored, and their own files, never anyone else's. Checked
 * against the contract; synthetic values only.
 */
class ApplicantPageTest extends ApiTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private ReadingWorker worker;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private SqsClient sqs;

    @Autowired
    private S3Client s3;

    private DecidedApplications sent;
    private String username;
    private Browser applicant;

    @BeforeEach
    void anApplicant() {
        sent = new DecidedApplications(jdbc, s3, sqs, worker);
        sent.drain("applications");
        TestGateway.reset();
        username = TestKeycloak.newApplicant();
        applicant = signedInAsApplicant(username);
    }

    @AfterEach
    void gatewayWorksAgain() {
        TestGateway.reset();
    }

    private UUID send() {
        return sent.send(
                DecidedApplications.GOOD_FORM,
                "page-" + UUID.randomUUID() + "@example.test",
                TestKeycloak.userId("applicants", username));
    }

    private List<String> steps(UUID id) {
        return timeline(id)
                .valueStream()
                .map(step -> step.path("step").asString())
                .toList();
    }

    private JsonNode timeline(UUID id) {
        HttpResponse<String> response = get(applicant, "/applications/" + id);
        assertThat(response.statusCode()).isEqualTo(200);
        return JSON.readTree(response.body()).path("timeline");
    }

    @Test
    void a_sent_application_has_only_sent_until_it_is_read() {
        UUID id = send();

        JsonNode timeline = timeline(id);

        assertThat(timeline).hasSize(1);
        assertThat(timeline.get(0).path("step").asString()).isEqualTo("sent");
        assertThat(Instant.parse(timeline.get(0).path("at").asString())).isEqualTo(DecidedApplications.SENT_AT);
    }

    @Test
    void a_decided_application_shows_read_then_its_outcome_in_order() throws InterruptedException {
        TestGateway.reads(DecidedApplications.goodReadings());
        TestGateway.answers(DecidedApplications.ALL_YES);
        UUID id = send();
        sent.decideUntil(id, "accepted");

        JsonNode timeline = timeline(id);

        assertThat(steps(id)).containsExactly("sent", "read", "accepted");
        List<Instant> times = timeline.valueStream()
                .map(step -> Instant.parse(step.path("at").asString()))
                .toList();
        assertThat(times).isSorted();
    }

    @Test
    void after_a_person_it_shows_with_admin_then_the_outcome_without_saying_who() throws InterruptedException {
        TestGateway.reads(DecidedApplications.goodReadings());
        Map<String, String> answers = new HashMap<>(DecidedApplications.ALL_YES);
        answers.remove("signed-by-both"); // answered unsure
        TestGateway.answers(answers);
        UUID id = send();
        sent.decideUntil(id, "with-admin");
        assertThat(steps(id)).containsExactly("sent", "read", "with-admin");

        Browser admin = signedIn("admins");
        HttpResponse<String> review = ApiContract.check(
                "POST",
                admin.postJson(
                        api() + "/admin/applications/" + id + "/review",
                        Map.of("X-XSRF-TOKEN", admin.cookie("XSRF-TOKEN").orElse("")),
                        "{\"decision\": \"reject\", \"reason\": \"Send the signed page.\"}"));
        assertThat(review.statusCode()).isEqualTo(201);

        assertThat(steps(id)).containsExactly("sent", "read", "with-admin", "rejected");
        // Each step is only what and when: nothing says the checks or a person decided.
        assertThat(timeline(id)
                        .valueStream()
                        .map(step -> step.propertyNames().stream().toList()))
                .allSatisfy(names -> assertThat(names).containsExactly("step", "at"));
    }

    @Test
    void an_applicant_opens_their_own_file_inline_never_cached_and_unlogged() {
        UUID id = send();

        HttpResponse<byte[]> response =
                ApiContract.check("GET", applicant.getBytes(api() + "/applications/" + id + "/documents/id-card"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(DecidedApplications.JPEG);
        assertThat(response.headers().firstValue("content-disposition")).hasValue("inline; filename=\"id-card.jpg\"");
        assertThat(response.headers().allValues("cache-control")).containsExactly("no-store");
        assertThat(jdbc.sql("SELECT count(*) FROM access_log WHERE application_id = ?")
                        .param(id)
                        .query(Integer.class)
                        .single())
                .isZero();
    }

    @Test
    void someone_elses_file_or_a_missing_one_is_not_found_and_admins_and_strangers_are_refused() {
        UUID id = send();
        Browser other = signedInAsApplicant(TestKeycloak.newApplicant());

        assertThat(fileStatus(other, id, "id-card")).isEqualTo(404);
        assertThat(fileStatus(applicant, id, "passport")).isEqualTo(404);
        assertThat(fileStatus(applicant, UUID.randomUUID(), "id-card")).isEqualTo(404);
        assertThat(fileStatus(signedIn("admins"), id, "id-card")).isEqualTo(403);
        assertThat(fileStatus(new Browser(), id, "id-card")).isEqualTo(401);
    }

    private int fileStatus(Browser browser, UUID id, String documentId) {
        return ApiContract.check("GET", browser.getBytes(api() + "/applications/" + id + "/documents/" + documentId))
                .statusCode();
    }
}
