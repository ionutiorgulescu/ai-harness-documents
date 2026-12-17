package lab.aidocuments.core.applications;

import java.math.BigDecimal;

/**
 * A value as the applicant sent it, before it is checked against its field. Text, a number or
 * yes/no are what the contract allows; {@link Other} is anything else the request held, so the
 * check can say what was expected instead of the reader failing.
 */
public sealed interface FieldValue {

    record Text(String text) implements FieldValue {}

    record Amount(BigDecimal amount) implements FieldValue {}

    record YesNo(boolean yes) implements FieldValue {}

    /** A list, an object or a null: never valid for a field. */
    record Other() implements FieldValue {}
}
