package lab.aidocuments.app.readings;

import java.util.UUID;

/**
 * What the worker does next, for the same message, once every document of an application is read
 * (ADR 0039): deciding it. An interface here, implemented elsewhere, so reading doesn't depend on
 * what comes after it; like a NestJS provider token another module fills.
 */
public interface AfterReading {

    /** Runs after the application is read; throwing leaves the message for SQS to give again. */
    void afterReading(UUID applicationId);
}
