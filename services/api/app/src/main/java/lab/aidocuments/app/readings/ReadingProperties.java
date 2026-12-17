package lab.aidocuments.app.readings;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The reading worker ({@code documents.reading} in application.yaml).
 *
 * @param gatewayUrl where the model gateway listens
 * @param gatewayTimeout how long one document may take at the gateway
 * @param pollEvery the wait between looks at the queue, once it was found empty
 * @param waitTime how long one look waits for a message (SQS long polling, at most 20 seconds)
 * @param messagesAtOnce how many applications one look takes (SQS allows 1 to 10)
 * @param documentsAtOnce how many documents of an application are read at the same time
 * @param visibilityTimeout how long a taken message stays hidden from other looks: longer than
 *     reading an application takes, or a second worker would read it too
 * @param encryptionKey AES-256 key, base64, that encrypts what was read (ADR 0038)
 * @param scheduled whether the worker runs by itself; the tests run it by hand
 */
@ConfigurationProperties("documents.reading")
@Validated
public record ReadingProperties(
        @NotNull URI gatewayUrl,
        @NotNull Duration gatewayTimeout,
        @NotNull Duration pollEvery,
        @NotNull Duration waitTime,
        @Min(1) @Max(10) int messagesAtOnce,
        @Min(1) int documentsAtOnce,
        @NotNull Duration visibilityTimeout,
        @NotBlank String encryptionKey,
        boolean scheduled) {}
