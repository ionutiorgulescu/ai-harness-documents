package lab.aidocuments.app.aws;

import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Where S3 and SQS are ({@code documents.aws} in application.yaml).
 *
 * @param endpoint LocalStack's address; leave unset on AWS, where the SDK finds each service
 * @param region the AWS region, an EU one (the data is EU personal data)
 * @param bucket the private, encrypted bucket for documents
 * @param queue the queue the agent reads applications from
 */
@ConfigurationProperties("documents.aws")
@Validated
public record AwsProperties(
        @Nullable URI endpoint,
        @NotBlank String region,
        @NotBlank String bucket,
        @NotBlank String queue) {}
