package lab.aidocuments.core.deciding;

import java.util.List;
import lab.aidocuments.core.casetypes.Rules;
import lab.aidocuments.core.rules.Value;
import org.jspecify.annotations.Nullable;

/** One rule's result, with what it was based on: the audit log records it all (ADR 0041). */
public sealed interface RuleResult {

    String id();

    Result result();

    Rules.IfFails ifFails();

    /** The case type's reason, shown when the rule fails. */
    String reason();

    /**
     * A fixed rule: the values it compared, in the order of its fields, or the fields it found
     * empty when it couldn't run.
     */
    record Fixed(
            String id,
            Result result,
            Rules.IfFails ifFails,
            String reason,
            String check,
            List<String> fields,
            List<Value> values,
            List<String> missing)
            implements RuleResult {

        public Fixed {
            fields = List.copyOf(fields);
            values = List.copyOf(values);
            missing = List.copyOf(missing);
        }
    }

    /** A model rule: the gateway's answer, or none when the document wasn't asked about. */
    record Model(
            String id,
            Result result,
            Rules.IfFails ifFails,
            String reason,
            String document,
            @Nullable ModelAnswer answer)
            implements RuleResult {}
}
