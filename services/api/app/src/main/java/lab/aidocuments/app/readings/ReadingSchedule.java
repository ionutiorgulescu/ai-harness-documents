package lab.aidocuments.app.readings;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Runs the worker every {@code documents.reading.poll-every}, like a NestJS {@code @Interval}. A
 * look starts only after the last one ended, so one instance never reads two batches at once.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = "documents.reading.scheduled", matchIfMissing = true)
class ReadingSchedule {

    private final ReadingWorker worker;

    ReadingSchedule(ReadingWorker worker) {
        this.worker = worker;
    }

    @Scheduled(fixedDelayString = "${documents.reading.poll-every}")
    void readWaiting() {
        worker.readWaiting();
    }
}
