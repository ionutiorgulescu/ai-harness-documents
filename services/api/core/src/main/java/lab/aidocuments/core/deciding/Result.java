package lab.aidocuments.core.deciding;

/** What one rule came to (ADR 0039). Only {@link #PASSED} counts as passed. */
public enum Result {
    PASSED,
    FAILED,
    /** The facts allow more than one reading, or the model couldn't tell. */
    UNSURE,
    /** A value the rule needs is missing: a field wasn't read, or the model wasn't asked. */
    NOT_RUN
}
