package lab.aidocuments.core.deciding;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.DocumentType;
import lab.aidocuments.core.casetypes.Field;
import lab.aidocuments.core.casetypes.Rules;
import lab.aidocuments.core.casetypes.Rules.Escalation;
import lab.aidocuments.core.casetypes.Rules.IfFails;
import lab.aidocuments.core.rules.FixedCheck;
import lab.aidocuments.core.rules.FixedChecks;
import lab.aidocuments.core.rules.Value;
import lab.aidocuments.core.rules.Verdict;
import org.jspecify.annotations.Nullable;

/**
 * Runs every rule of a case type and decides (ADR 0033, 0039).
 *
 * <ul>
 *   <li>Every rule runs, even after one has failed, so the results and the reasons are complete.
 *   <li>Any failed {@code reject} rule rejects, whatever else happened.
 *   <li>Otherwise a failed {@code admin} rule, or an escalation, sends it to an admin.
 *   <li>A rule that is unsure or not run never counts as passed: it sends the application to an
 *       admin even when the case type lists no escalation for it. Never accepted on a guess.
 * </ul>
 */
public final class Decider {

    private Decider() {}

    /**
     * Decides one application. {@code answers} are the gateway's, by model rule id; a model rule
     * without one is not run.
     */
    public static Decision decide(CaseType caseType, Facts facts, Map<String, ModelAnswer> answers) {
        Rules rules = caseType.rules();
        List<RuleResult> results = new ArrayList<>();
        for (Rules.Fixed rule : rules.fixed()) {
            results.add(fixed(rule, facts));
        }
        for (Rules.Model rule : rules.model()) {
            results.add(model(rule, answers.get(rule.id())));
        }

        Set<Escalation> escalations = EnumSet.noneOf(Escalation.class);
        if (any(results, Result.UNSURE)) {
            escalations.add(Escalation.ANY_UNSURE);
        }
        boolean listsNotRead = rules.escalate().contains(Escalation.FIELD_NOT_READ);
        if (any(results, Result.NOT_RUN) || (listsNotRead && anyFieldNotRead(caseType, facts))) {
            escalations.add(Escalation.FIELD_NOT_READ);
        }

        List<String> rejections = failed(results, IfFails.REJECT);
        if (!rejections.isEmpty()) {
            return new Decision(Outcome.REJECTED, results, escalations, rejections);
        }
        List<String> forAdmin = failed(results, IfFails.ADMIN);
        if (!forAdmin.isEmpty() || !escalations.isEmpty()) {
            return new Decision(Outcome.WITH_ADMIN, results, escalations, forAdmin);
        }
        return new Decision(Outcome.ACCEPTED, results, escalations, List.of());
    }

    private static RuleResult.Fixed fixed(Rules.Fixed rule, Facts facts) {
        FixedCheck check = FixedChecks.named(rule.check())
                .orElseThrow(() ->
                        new IllegalStateException("rule " + rule.id() + " names the unknown check " + rule.check()));
        List<Value> values = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String field : rule.fields()) {
            Optional<Value> value = facts.value(field);
            value.ifPresentOrElse(values::add, () -> missing.add(field));
        }
        Result result;
        if (missing.isEmpty()) {
            Verdict verdict = check.run(values, new FixedCheck.Arguments(rule.days(), rule.max()));
            result = switch (verdict) {
                case PASS -> Result.PASSED;
                case FAIL -> Result.FAILED;
                case UNSURE -> Result.UNSURE;
            };
        } else {
            result = Result.NOT_RUN;
        }
        return new RuleResult.Fixed(
                rule.id(), result, rule.ifFails(), rule.reason(), rule.check(), rule.fields(), values, missing);
    }

    private static RuleResult.Model model(Rules.Model rule, @Nullable ModelAnswer answer) {
        Result result = switch (answer) {
            case null -> Result.NOT_RUN;
            case ModelAnswer.Given given -> given.yes() ? Result.PASSED : Result.FAILED;
            case ModelAnswer.Unsure unsure -> Result.UNSURE;
        };
        return new RuleResult.Model(rule.id(), result, rule.ifFails(), rule.reason(), rule.document(), answer);
    }

    private static boolean any(List<RuleResult> results, Result result) {
        return results.stream().anyMatch(r -> r.result() == result);
    }

    private static List<String> failed(List<RuleResult> results, IfFails ifFails) {
        return results.stream()
                .filter(r -> r.result() == Result.FAILED && r.ifFails() == ifFails)
                .map(RuleResult::reason)
                .toList();
    }

    // Every field a document type reads, whether a rule uses it or not.
    private static boolean anyFieldNotRead(CaseType caseType, Facts facts) {
        for (DocumentType document : caseType.documents()) {
            for (Field field : document.read()) {
                if (facts.value(document.id() + "." + field.id()).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }
}
