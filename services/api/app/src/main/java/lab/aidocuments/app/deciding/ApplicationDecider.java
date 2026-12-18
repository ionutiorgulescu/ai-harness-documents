package lab.aidocuments.app.deciding;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import lab.aidocuments.app.applications.ApplicationsProperties;
import lab.aidocuments.app.aws.AwsProperties;
import lab.aidocuments.app.outbox.OutboxRow;
import lab.aidocuments.app.readings.AfterReading;
import lab.aidocuments.app.readings.GatewayClient;
import lab.aidocuments.app.readings.ReadingCodec;
import lab.aidocuments.app.readings.ReadingProperties;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.CaseTypes;
import lab.aidocuments.core.casetypes.Rules;
import lab.aidocuments.core.deciding.Decider;
import lab.aidocuments.core.deciding.Decision;
import lab.aidocuments.core.deciding.Facts;
import lab.aidocuments.core.deciding.ModelAnswer;
import lab.aidocuments.core.deciding.Outcome;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Decides an application once it is read (ADR 0039), for the same queue message: the facts from
 * the form and the readings, each document's questions to the gateway, the rules run in core, and
 * the decision saved once with its audit log, the status and the email.
 *
 * <p>A gateway failure throws, so the message stays and SQS gives it again; the status stays
 * {@code checking}. An application already decided is left as it is: a repeated message costs
 * nothing. A case type without rules is stored, never decided: its applications stay {@code read}.
 */
@Component
class ApplicationDecider implements AfterReading {

    private static final Logger log = LoggerFactory.getLogger(ApplicationDecider.class);

    private final DecisionStore store;
    private final GatewayClient gateway;
    private final ReadingCodec codec;
    private final S3Client s3;
    private final AwsProperties aws;
    private final CaseTypes caseTypes;
    private final ZoneId applicantsZone;
    private final JsonMapper json;
    private final Clock clock;
    private final Semaphore atTheGateway;

    ApplicationDecider(
            DecisionStore store,
            GatewayClient gateway,
            ReadingCodec codec,
            S3Client s3,
            AwsProperties aws,
            CaseTypes caseTypes,
            ApplicationsProperties applications,
            ReadingProperties reading,
            JsonMapper json,
            Clock clock) {
        this.store = store;
        this.gateway = gateway;
        this.codec = codec;
        this.s3 = s3;
        this.aws = aws;
        this.caseTypes = caseTypes;
        this.applicantsZone = applications.timeZone();
        this.json = json;
        this.clock = clock;
        this.atTheGateway = new Semaphore(reading.documentsAtOnce());
    }

    @Override
    public void afterReading(UUID applicationId) {
        if (store.decided(applicationId)) {
            return;
        }
        DecisionStore.Application application = store.application(applicationId)
                .orElseThrow(() -> new IllegalStateException("No application " + applicationId));
        CaseType caseType = caseTypes
                .version(application.caseTypeId(), application.caseTypeVersion())
                .orElseThrow(() -> new IllegalStateException(
                        "No case type " + application.caseTypeId() + " version " + application.caseTypeVersion()));
        if (caseType.rules().equals(Rules.NONE)) {
            return;
        }
        store.moveStatus(applicationId, "read", "checking");

        // "today" in a rule is the day the application was sent, in the applicants' time zone: a
        // filing is on time or late when it is sent, however long the queue took.
        LocalDate sentOn = LocalDate.ofInstant(application.sentAt(), applicantsZone);
        Facts facts = Facts.of(
                ApplicationFacts.of(caseType, json.readTree(application.formValues()), readings(applicationId)),
                sentOn);
        List<AuditSteps.ModelCall> calls = ask(applicationId, caseType);
        Decision decision = Decider.decide(caseType, facts, answers(calls));

        boolean saved = store.save(
                applicationId,
                new DecisionStore.Decided(
                        Words.of(decision.outcome()),
                        caseType.id(),
                        caseType.version(),
                        json.writeValueAsString(decision.reasons()),
                        json.writeValueAsString(decision.escalations().stream()
                                .map(Words::of)
                                .sorted()
                                .toList())),
                encrypted(applicationId, AuditSteps.of(decision, calls, json)),
                email(applicationId, application.email(), caseType, decision),
                clock.instant());
        // Ids, the outcome and counts only: values and evidence are personal data.
        log.info(
                "{} application {}: {}, {} rules, {} model calls",
                saved ? "Decided" : "Already decided",
                applicationId,
                Words.of(decision.outcome()),
                decision.results().size(),
                calls.size());
    }

    private Map<String, JsonNode> readings(UUID applicationId) {
        Map<String, JsonNode> opened = new HashMap<>();
        store.readings(applicationId)
                .forEach((document, stored) ->
                        opened.put(document, json.readTree(codec.open(stored, applicationId, document))));
        return opened;
    }

    /** One {@code /check} call per document with questions, a few documents at once. */
    private List<AuditSteps.ModelCall> ask(UUID applicationId, CaseType caseType) {
        Map<String, List<Rules.Model>> byDocument = new java.util.LinkedHashMap<>();
        for (Rules.Model rule : caseType.rules().model()) {
            byDocument.computeIfAbsent(rule.document(), d -> new ArrayList<>()).add(rule);
        }
        Map<String, String> keys = store.documents(applicationId);
        List<Future<AuditSteps.ModelCall>> calls = new ArrayList<>();
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            byDocument.forEach((document, rules) -> {
                String key = keys.get(document);
                if (key != null) { // a document not sent: its rules aren't run
                    calls.add(threads.submit(() -> ask(document, key, rules)));
                }
            });
            List<AuditSteps.ModelCall> done = new ArrayList<>();
            for (Future<AuditSteps.ModelCall> call : calls) {
                done.add(waitFor(call));
            }
            return done;
        }
    }

    private AuditSteps.ModelCall ask(String document, String s3Key, List<Rules.Model> rules) {
        byte[] file = s3.getObjectAsBytes(
                        request -> request.bucket(aws.bucket()).key(s3Key))
                .asByteArray();
        List<GatewayClient.Question> questions = rules.stream()
                .map(rule -> new GatewayClient.Question(rule.id(), rule.question()))
                .toList();
        atTheGateway.acquireUninterruptibly();
        try {
            return new AuditSteps.ModelCall(
                    document, rules.stream().map(Rules.Model::id).toList(), gateway.check(file, questions));
        } finally {
            atTheGateway.release();
        }
    }

    /** The answers by rule id: the gateway answers in the order asked. */
    private static Map<String, ModelAnswer> answers(List<AuditSteps.ModelCall> calls) {
        Map<String, ModelAnswer> answers = new HashMap<>();
        for (AuditSteps.ModelCall call : calls) {
            for (int i = 0; i < call.ruleIds().size(); i++) {
                answers.put(call.ruleIds().get(i), answer(call.check().answers().get(i)));
            }
        }
        return answers;
    }

    private static ModelAnswer answer(GatewayClient.Answer answer) {
        boolean given = "yes".equals(answer.answer()) || "no".equals(answer.answer());
        if (given && answer.evidence() != null && answer.page() != null) {
            return new ModelAnswer.Given("yes".equals(answer.answer()), answer.evidence(), answer.page());
        }
        return new ModelAnswer.Unsure(answer.reason() != null ? answer.reason() : "no-evidence", answer.detail());
    }

    private List<DecisionStore.SealedStep> encrypted(UUID applicationId, List<AuditSteps.Step> steps) {
        List<DecisionStore.SealedStep> rows = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            AuditSteps.Step step = steps.get(i);
            int number = i + 1;
            ObjectNode secret = step.secret();
            byte[] encrypted = secret == null
                    ? null
                    // Bound to this application and step: a sealed value moved to another row fails to open.
                    : codec.seal(json.writeValueAsBytes(secret), applicationId, "audit/" + number);
            rows.add(new DecisionStore.SealedStep(
                    number,
                    step.kind(),
                    step.ruleId(),
                    step.result(),
                    json.writeValueAsString(step.detail()),
                    encrypted));
        }
        return rows;
    }

    /** The email for an accepted or rejected application; with an admin, none yet (phase 8). */
    private DecisionStore.@Nullable ToSend email(
            UUID applicationId, @Nullable String to, CaseType caseType, Decision decision) {
        if (to == null || decision.outcome() == Outcome.WITH_ADMIN) {
            return null;
        }
        ObjectNode payload = json.createObjectNode()
                .put("applicationId", applicationId.toString())
                .put("to", to)
                .put("caseTypeTitle", caseType.title())
                .put("outcome", Words.of(decision.outcome()));
        decision.reasons().forEach(payload.putArray("reasons")::add);
        return new DecisionStore.ToSend(OutboxRow.DECIDED_EMAIL, json.writeValueAsString(payload));
    }

    private static AuditSteps.ModelCall waitFor(Future<AuditSteps.ModelCall> call) {
        try {
            return call.get();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException failure) {
                throw failure;
            }
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while checking", e);
        }
    }
}
