package lab.aidocuments.core.deciding;

import java.util.List;
import java.util.Set;
import lab.aidocuments.core.casetypes.Rules;

/**
 * The outcome, every rule's result in the case type's order (fixed, then model), the escalations
 * that apply, and the reasons: those of the failed {@code reject} rules when rejected, for the
 * applicant; those of the failed {@code admin} rules when with an admin; none when accepted.
 */
public record Decision(
        Outcome outcome, List<RuleResult> results, Set<Rules.Escalation> escalations, List<String> reasons) {

    public Decision {
        results = List.copyOf(results);
        escalations = Set.copyOf(escalations);
        reasons = List.copyOf(reasons);
    }
}
