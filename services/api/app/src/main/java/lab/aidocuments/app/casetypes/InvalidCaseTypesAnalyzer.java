package lab.aidocuments.app.casetypes;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/**
 * Turns {@link InvalidCaseTypes} into Spring Boot's "APPLICATION FAILED TO START" report: the
 * problems, file and line first, instead of a stack trace.
 */
public final class InvalidCaseTypesAnalyzer extends AbstractFailureAnalyzer<InvalidCaseTypes> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, InvalidCaseTypes cause) {
        return new FailureAnalysis(
                cause.getMessage(),
                "Fix the files listed, or check them with `pnpm case-types:check`. A published version is never "
                        + "edited: add the next version instead (ADR 0025).",
                cause);
    }
}
