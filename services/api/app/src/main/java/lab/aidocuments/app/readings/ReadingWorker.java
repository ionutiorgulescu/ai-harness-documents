package lab.aidocuments.app.readings;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import lab.aidocuments.app.applications.ApplicationsProperties;
import lab.aidocuments.app.aws.AwsProperties;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.CaseTypes;
import lab.aidocuments.core.casetypes.DocumentType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the applications on the queue (ADR 0036), then hands each to what comes next (deciding,
 * ADR 0039). For each message: the application and its case-type version, each document from S3
 * to the gateway, each reading saved as it comes, then {@link AfterReading}, and the message
 * deleted only once all of that is done. A failure leaves the message: SQS gives it
 * again after the visibility timeout, and after the fifth time moves it to the dead-letter queue.
 * Documents already read aren't sent again, so a repeated message costs nothing.
 *
 * <p>Like a NestJS service a {@code @nestjs/schedule} interval calls; {@link ReadingSchedule} is
 * that interval, and the tests call {@link #readWaiting} themselves.
 */
@Component
public class ReadingWorker {

    private static final Logger log = LoggerFactory.getLogger(ReadingWorker.class);

    private final SqsClient sqs;
    private final S3Client s3;
    private final AwsProperties aws;
    private final ReadingProperties settings;
    private final ZoneId applicantsZone;
    private final ReadingStore store;
    private final GatewayClient gateway;
    private final ReadingCodec codec;
    private final CaseTypes caseTypes;
    private final JsonMapper json;
    private final Clock clock;
    private final List<AfterReading> next;
    // How many documents are at the gateway at once, across every application this API reads.
    private final Semaphore atTheGateway;
    private volatile @Nullable String queueUrl;

    ReadingWorker(
            SqsClient sqs,
            S3Client s3,
            AwsProperties aws,
            ReadingProperties settings,
            ApplicationsProperties applications,
            ReadingStore store,
            GatewayClient gateway,
            ReadingCodec codec,
            CaseTypes caseTypes,
            JsonMapper json,
            Clock clock,
            List<AfterReading> next) {
        this.sqs = sqs;
        this.s3 = s3;
        this.aws = aws;
        this.settings = settings;
        this.applicantsZone = applications.timeZone();
        this.store = store;
        this.gateway = gateway;
        this.codec = codec;
        this.caseTypes = caseTypes;
        this.json = json;
        this.clock = clock;
        this.next = List.copyOf(next);
        this.atTheGateway = new Semaphore(settings.documentsAtOnce());
    }

    /** One look at the queue: reads what it finds. Returns how many applications were finished. */
    public int readWaiting() {
        List<Message> messages = sqs.receiveMessage(request -> request.queueUrl(queueUrl())
                        .maxNumberOfMessages(settings.messagesAtOnce())
                        .waitTimeSeconds((int) settings.waitTime().toSeconds())
                        .visibilityTimeout((int) settings.visibilityTimeout().toSeconds())
                        // A long poll waits up to waitTime: more than the client's 10 s for one call.
                        .overrideConfiguration(
                                call -> call.apiCallTimeout(settings.waitTime().plusSeconds(10))))
                .messages();
        int finished = 0;
        for (Message message : messages) {
            try {
                UUID applicationId = applicationId(message.body());
                read(applicationId);
                next.forEach(step -> step.afterReading(applicationId));
                sqs.deleteMessage(request -> request.queueUrl(queueUrl()).receiptHandle(message.receiptHandle()));
                finished++;
            } catch (RuntimeException e) {
                // Ids and what went wrong only: values read are personal data, and never in errors.
                log.warn(
                        "Message {} not read, SQS gives it again later: {}: {}",
                        message.messageId(),
                        e.getClass().getSimpleName(),
                        e.getMessage());
            }
        }
        return finished;
    }

    /** Reads every document of the application that has fields and no reading yet. */
    void read(UUID applicationId) {
        ReadingStore.Application application = store.application(applicationId)
                .orElseThrow(() -> new IllegalStateException("No application " + applicationId));
        CaseType caseType = caseTypes
                .version(application.caseTypeId(), application.caseTypeVersion())
                .orElseThrow(() -> new IllegalStateException(
                        "No case type " + application.caseTypeId() + " version " + application.caseTypeVersion()));
        store.moveStatus(applicationId, "received", "reading");

        Map<String, String> keys = store.documents(applicationId);
        Set<String> done = store.read(applicationId);
        // "today" in a date limit is the day it was sent, in the applicants' time zone (ADR 0027).
        LocalDate sentOn = LocalDate.ofInstant(application.sentAt(), applicantsZone);
        List<DocumentType> toRead = caseType.documents().stream()
                .filter(document -> !document.read().isEmpty())
                .filter(document -> keys.containsKey(document.id()) && !done.contains(document.id()))
                .toList();

        // Each document on its own virtual thread; the semaphore keeps the gateway from a crowd.
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> reads = new ArrayList<>();
            for (DocumentType document : toRead) {
                String s3Key = keys.getOrDefault(document.id(), ""); // there: toRead keeps only these
                reads.add(threads.submit(() -> readDocument(applicationId, document, s3Key, sentOn)));
            }
            for (Future<?> read : reads) {
                waitFor(read);
            }
        }
        store.moveStatus(applicationId, "reading", "read");
    }

    private void readDocument(UUID applicationId, DocumentType document, String s3Key, LocalDate sentOn) {
        byte[] file = s3.getObjectAsBytes(
                        request -> request.bucket(aws.bucket()).key(s3Key))
                .asByteArray();
        GatewayClient.Reading reading;
        atTheGateway.acquireUninterruptibly();
        try {
            reading = gateway.read(file, GatewayFields.of(document.read(), sentOn, json));
        } finally {
            atTheGateway.release();
        }
        byte[] sealed = codec.seal(json.writeValueAsBytes(reading.fields()), applicationId, document.id());
        store.save(applicationId, document.id(), reading, sealed, clock.instant());
        log.info(
                "Read document {} of application {} with {} {} in {} ms: {} fields read, {} not",
                document.id(),
                applicationId,
                reading.provider(),
                reading.model(),
                reading.durationMs(),
                reading.fieldsRead(),
                reading.fieldsNotRead());
    }

    private static void waitFor(Future<?> read) {
        try {
            read.get();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException failure) {
                throw failure;
            }
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while reading", e);
        }
    }

    /** The message is the outbox payload {@code {"applicationId": "..."}} (ADR 0028). */
    private UUID applicationId(String body) {
        return UUID.fromString(json.readTree(body).path("applicationId").asString());
    }

    /** Looked up once it is needed, so the API starts even while SQS is away. */
    private String queueUrl() {
        String url = queueUrl;
        if (url == null) {
            url = sqs.getQueueUrl(request -> request.queueName(aws.queue())).queueUrl();
            queueUrl = url;
        }
        return url;
    }
}
