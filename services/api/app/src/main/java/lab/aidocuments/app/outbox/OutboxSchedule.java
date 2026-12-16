package lab.aidocuments.app.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Runs the relay every {@code documents.outbox.poll-every}, like a NestJS {@code @Interval}. A
 * pass starts only after the last one ended, so passes never overlap in one instance.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = "documents.outbox.scheduled", matchIfMissing = true)
class OutboxSchedule {

    private final OutboxRelay relay;

    OutboxSchedule(OutboxRelay relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${documents.outbox.poll-every}")
    void sendDue() {
        relay.sendDue();
    }
}
