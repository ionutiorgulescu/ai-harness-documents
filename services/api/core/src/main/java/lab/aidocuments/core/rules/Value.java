package lab.aidocuments.core.rules;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A value a fixed check looks at: one typed in the form, read from a document, or today. */
public sealed interface Value {

    Kind kind();

    /** The kinds of value checks take; a rule may give a check only fields of its kinds. */
    enum Kind {
        TEXT,
        NUMBER,
        DATE;

        @Override
        public String toString() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    record Text(String text) implements Value {
        @Override
        public Kind kind() {
            return Kind.TEXT;
        }
    }

    record Amount(BigDecimal amount) implements Value {
        @Override
        public Kind kind() {
            return Kind.NUMBER;
        }
    }

    record Day(LocalDate day) implements Value {
        @Override
        public Kind kind() {
            return Kind.DATE;
        }
    }
}
