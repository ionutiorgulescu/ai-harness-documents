package lab.aidocuments.core.casetypes;

import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What the agent checks for a case type, grouped by kind (ADR 0005, 0033). A case type without
 * rules has {@link #NONE}: its applications are stored, never decided.
 */
public record Rules(List<Fixed> fixed, List<Model> model, List<Escalation> escalate) {

    public static final Rules NONE = new Rules(List.of(), List.of(), List.of());

    public Rules {
        fixed = List.copyOf(fixed);
        model = List.copyOf(model);
        escalate = List.copyOf(escalate);
    }

    /** What a failed rule leads to. An unsure result always goes to an admin. */
    public enum IfFails {
        REJECT,
        ADMIN
    }

    /** When an admin decides, whatever the rules say. */
    public enum Escalation {
        /** A rule couldn't decide. */
        ANY_UNSURE,
        /** A field to read from a document couldn't be read. */
        FIELD_NOT_READ
    }

    /**
     * A check run in code, named by {@code check} from {@code lab.aidocuments.core.rules.FixedChecks}.
     * Each of {@code fields} is {@code form.<field>}, {@code <document>.<field>} or {@code today}.
     */
    public record Fixed(
            String id,
            String check,
            List<String> fields,
            @Nullable Integer days,
            @Nullable BigDecimal max,
            IfFails ifFails,
            String reason) {

        public Fixed {
            fields = List.copyOf(fields);
        }
    }

    /** A yes-or-no question the model answers about one document, quoting its evidence. */
    public record Model(String id, String document, String question, IfFails ifFails, String reason) {}
}
