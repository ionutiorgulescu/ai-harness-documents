package lab.aidocuments.core.casetypes;

import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A value: one the applicant types in a form, or one read from a document. Each type carries the
 * limits it allows (ADR 0024), with the schema's defaults already applied.
 */
public sealed interface Field {

    String id();

    String label();

    @Nullable String help();

    boolean required();

    record Text(
            String id,
            String label,
            @Nullable String help,
            boolean required,
            @Nullable Integer minLength,
            int maxLength,
            @Nullable String pattern,
            boolean multiline)
            implements Field {}

    record Date(
            String id,
            String label,
            @Nullable String help,
            boolean required,
            @Nullable DateLimit min,
            @Nullable DateLimit max)
            implements Field {}

    record Numeric(
            String id,
            String label,
            @Nullable String help,
            boolean required,
            @Nullable BigDecimal min,
            @Nullable BigDecimal max,
            boolean integer,
            @Nullable String unit)
            implements Field {}

    record Choice(String id, String label, @Nullable String help, boolean required, List<Option> options)
            implements Field {
        public Choice {
            options = List.copyOf(options);
        }
    }

    record YesNo(String id, String label, @Nullable String help, boolean required) implements Field {}

    record Email(String id, String label, @Nullable String help, boolean required) implements Field {}

    // One answer to a choice: what is stored, and what is shown.
    record Option(String value, String label) {}
}
