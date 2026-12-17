package lab.aidocuments.core.rules;

import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One fixed check: its name in case-type files, the kinds of values it takes in order, and
 * whether it needs a number of days or a limit.
 */
public record FixedCheck(String name, List<Value.Kind> takes, boolean usesDays, boolean usesMax, Body body) {

    public FixedCheck {
        takes = List.copyOf(takes);
    }

    /** The arguments a rule gives besides its fields. */
    public record Arguments(
            @Nullable Integer days, @Nullable BigDecimal max) {
        public static final Arguments NONE = new Arguments(null, null);
    }

    @FunctionalInterface
    public interface Body {
        Verdict apply(List<Value> values, Arguments arguments);
    }

    /**
     * Runs the check. The case-type loader has already made sure every rule gives it values of
     * the kinds it takes and the arguments it uses, so a mismatch here is a bug, not bad data.
     */
    public Verdict run(List<Value> values, Arguments arguments) {
        if (values.size() != takes.size()) {
            throw new IllegalArgumentException(name + " takes " + takes.size() + " values, not " + values.size());
        }
        for (int i = 0; i < values.size(); i++) {
            if (values.get(i).kind() != takes.get(i)) {
                throw new IllegalArgumentException(name + " takes a " + takes.get(i) + " as value " + (i + 1)
                        + ", not a " + values.get(i).kind());
            }
        }
        if (usesDays && arguments.days() == null) {
            throw new IllegalArgumentException(name + " needs a number of days");
        }
        if (usesMax && arguments.max() == null) {
            throw new IllegalArgumentException(name + " needs a max");
        }
        return body.apply(values, arguments);
    }
}
