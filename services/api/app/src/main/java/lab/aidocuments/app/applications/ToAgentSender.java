package lab.aidocuments.app.applications;

import lab.aidocuments.app.aws.AwsProperties;
import lab.aidocuments.app.outbox.OutboxRow;
import lab.aidocuments.app.outbox.OutboxSender;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;

/**
 * Puts an application on the agent's queue (ADR 0007, 0028). The message is the outbox payload,
 * {@code {"applicationId": "..."}}: the agent reads the rest from the API, never from the queue.
 */
@Component
class ToAgentSender implements OutboxSender {

    private final SqsClient sqs;
    private final String queue;
    private volatile @Nullable String queueUrl;

    ToAgentSender(SqsClient sqs, AwsProperties aws) {
        this.sqs = sqs;
        this.queue = aws.queue();
    }

    @Override
    public String kind() {
        return OutboxRow.TO_AGENT;
    }

    @Override
    public void send(String payload) {
        sqs.sendMessage(message -> message.queueUrl(queueUrl()).messageBody(payload));
    }

    /** Looked up once it is needed, so the API starts even while SQS is away. */
    private String queueUrl() {
        String url = queueUrl;
        if (url == null) {
            url = sqs.getQueueUrl(request -> request.queueName(queue)).queueUrl();
            queueUrl = url;
        }
        return url;
    }
}
