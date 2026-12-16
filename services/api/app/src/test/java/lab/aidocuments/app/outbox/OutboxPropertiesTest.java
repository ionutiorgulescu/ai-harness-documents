package lab.aidocuments.app.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class OutboxPropertiesTest {

    private final OutboxProperties settings =
            new OutboxProperties(Duration.ofSeconds(2), 20, Duration.ofSeconds(10), Duration.ofMinutes(10), true);

    @Test
    void the_wait_doubles_after_each_failure() {
        assertThat(settings.retryAfter(1)).isEqualTo(Duration.ofSeconds(10));
        assertThat(settings.retryAfter(2)).isEqualTo(Duration.ofSeconds(20));
        assertThat(settings.retryAfter(4)).isEqualTo(Duration.ofSeconds(80));
    }

    @Test
    void and_stops_at_the_longest() {
        assertThat(settings.retryAfter(7)).isEqualTo(Duration.ofMinutes(10)); // 640 s would be past it
        assertThat(settings.retryAfter(1_000)).isEqualTo(Duration.ofMinutes(10));
    }
}
