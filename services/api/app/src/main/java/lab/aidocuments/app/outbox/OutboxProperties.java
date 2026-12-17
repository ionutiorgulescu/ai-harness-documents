package lab.aidocuments.app.outbox;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The outbox relay ({@code documents.outbox} in application.yaml).
 *
 * @param pollEvery how long the relay waits between looks for rows to send
 * @param batchSize how many rows it takes at once
 * @param firstRetryAfter the wait after a row's first failure, doubled after each next one
 * @param longestRetryAfter the most it waits between tries
 * @param scheduled whether the relay runs by itself; the tests run it by hand
 */
@ConfigurationProperties("documents.outbox")
@Validated
public record OutboxProperties(
        @NotNull Duration pollEvery,
        @Positive int batchSize,
        @NotNull Duration firstRetryAfter,
        @NotNull Duration longestRetryAfter,
        boolean scheduled) {

    /** The wait before the next try, after {@code failures} failures in a row (1 or more). */
    Duration retryAfter(int failures) {
        int doublings = Math.min(failures - 1, 20); // 2^20 times anything is past the longest
        Duration wait = firstRetryAfter.multipliedBy(1L << doublings);
        return wait.compareTo(longestRetryAfter) > 0 ? longestRetryAfter : wait;
    }
}
