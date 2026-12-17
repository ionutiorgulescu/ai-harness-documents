package lab.aidocuments.app.aws;

import java.net.URI;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.sqs.SqsClient;

/**
 * The S3 and SQS clients, built once (ADR 0029): like a NestJS provider that wraps
 * {@code new S3Client(...)} from {@code @aws-sdk/client-s3}. Blocking clients: every request
 * already runs on its own virtual thread.
 */
@Configuration(proxyBeanMethods = false)
class AwsConfig {

    @Bean(destroyMethod = "close")
    S3Client s3(AwsProperties aws) {
        var builder = S3Client.builder().region(Region.of(aws.region())).credentialsProvider(credentials(aws));
        URI endpoint = aws.endpoint();
        if (endpoint != null) {
            // LocalStack serves every bucket under one host: bucket in the path, not the hostname.
            builder.endpointOverride(endpoint).forcePathStyle(true);
        }
        return builder.build();
    }

    @Bean(destroyMethod = "close")
    SqsClient sqs(AwsProperties aws) {
        var builder = SqsClient.builder()
                .region(Region.of(aws.region()))
                .credentialsProvider(credentials(aws))
                // The outbox relay sends while holding its rows: a slow SQS mustn't hold them long.
                .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(10)));
        URI endpoint = aws.endpoint();
        if (endpoint != null) {
            builder.endpointOverride(endpoint);
        }
        return builder.build();
    }

    /**
     * LocalStack accepts any keys (ADR 0006: it doesn't check them), so fixed ones are used with it;
     * on AWS the SDK's usual chain finds the role's credentials.
     */
    private static AwsCredentialsProvider credentials(AwsProperties aws) {
        return aws.endpoint() != null
                ? StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"))
                : DefaultCredentialsProvider.builder().build();
    }
}
