package lab.aidocuments.core.deciding;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.DocumentType;
import lab.aidocuments.core.casetypes.Field;
import lab.aidocuments.core.casetypes.Rules;
import lab.aidocuments.core.casetypes.Rules.Escalation;
import lab.aidocuments.core.casetypes.Rules.IfFails;
import lab.aidocuments.core.rules.Value;
import org.junit.jupiter.api.Test;

class DeciderTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-17");

    private static final Rules.Fixed SAME_VIN = new Rules.Fixed(
            "same-vin",
            "same-text",
            List.of("form.vin", "contract.vin"),
            null,
            null,
            IfFails.REJECT,
            "The VIN differs.");
    private static final Rules.Fixed SELLER_NAME = new Rules.Fixed(
            "seller-name",
            "same-name",
            List.of("contract.seller-name", "form.name"),
            null,
            null,
            IfFails.REJECT,
            "The seller is someone else.");
    private static final Rules.Fixed RECENT = new Rules.Fixed(
            "recent",
            "within-days-before",
            List.of("contract.signed-on", "today"),
            30,
            null,
            IfFails.ADMIN,
            "The sale was long ago.");
    private static final Rules.Model SIGNED = new Rules.Model(
            "signed-by-both", "contract", "Is it signed by both?", IfFails.ADMIN, "It may not be signed.");

    private static final DocumentType CONTRACT = new DocumentType(
            "contract",
            "Contract",
            null,
            List.of("application/pdf"),
            10,
            List.of(
                    text("vin"),
                    text("seller-name"),
                    text("notes"),
                    new Field.Date("signed-on", "Signed on", null, true, null, null)));

    private static Field text(String id) {
        return new Field.Text(id, id, null, true, null, 100, null, false);
    }

    private static CaseType caseType(List<Escalation> escalate) {
        return new CaseType(
                "sale",
                1,
                "Sale",
                null,
                List.of(CONTRACT),
                List.of(text("vin"), text("name")),
                new Rules(List.of(SAME_VIN, SELLER_NAME, RECENT), List.of(SIGNED), escalate));
    }

    private static final CaseType SALE = caseType(List.of(Escalation.ANY_UNSURE, Escalation.FIELD_NOT_READ));

    private static Map<String, Value> good() {
        Map<String, Value> values = new HashMap<>();
        values.put("form.vin", new Value.Text("WVWZZZ1JZXW000001"));
        values.put("form.name", new Value.Text("Ana Popescu"));
        values.put("contract.vin", new Value.Text("wvwzzz1jzxw 000001"));
        values.put("contract.seller-name", new Value.Text("ANA POPESCU"));
        values.put("contract.notes", new Value.Text("none"));
        values.put("contract.signed-on", new Value.Day(TODAY.minusDays(5)));
        return values;
    }

    private static final Map<String, ModelAnswer> SIGNED_YES =
            Map.of("signed-by-both", new ModelAnswer.Given(true, "two signatures", 1));

    private static Decision decide(CaseType caseType, Map<String, Value> values, Map<String, ModelAnswer> answers) {
        return Decider.decide(caseType, Facts.of(values, TODAY), answers);
    }

    private static Decision decide(Map<String, Value> values) {
        return decide(SALE, values, SIGNED_YES);
    }

    private static Map<String, Result> results(Decision decision) {
        Map<String, Result> byId = new HashMap<>();
        decision.results().forEach(r -> byId.put(r.id(), r.result()));
        return byId;
    }

    @Test
    void every_rule_passing_accepts() {
        Decision decision = decide(good());

        assertThat(decision.outcome()).isEqualTo(Outcome.ACCEPTED);
        assertThat(decision.reasons()).isEmpty();
        assertThat(decision.escalations()).isEmpty();
        assertThat(decision.results())
                .extracting(RuleResult::id)
                .containsExactly("same-vin", "seller-name", "recent", "signed-by-both");
        assertThat(decision.results()).allMatch(r -> r.result() == Result.PASSED);
    }

    @Test
    void a_fixed_result_keeps_the_values_it_compared() {
        var vin = (RuleResult.Fixed) decide(good()).results().getFirst();

        assertThat(vin.check()).isEqualTo("same-text");
        assertThat(vin.values())
                .containsExactly(new Value.Text("WVWZZZ1JZXW000001"), new Value.Text("wvwzzz1jzxw 000001"));
        assertThat(vin.missing()).isEmpty();
    }

    @Test
    void a_failed_reject_rule_rejects_and_every_other_rule_still_runs() {
        Map<String, Value> values = good();
        values.put("contract.vin", new Value.Text("OTHER"));

        Decision decision = decide(values);

        assertThat(decision.outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(decision.reasons()).containsExactly("The VIN differs.");
        assertThat(results(decision))
                .containsEntry("same-vin", Result.FAILED)
                .containsEntry("seller-name", Result.PASSED)
                .containsEntry("recent", Result.PASSED)
                .containsEntry("signed-by-both", Result.PASSED);
    }

    @Test
    void a_rejection_wins_over_unsure_and_admin_failures_and_lists_every_reason() {
        Map<String, Value> values = good();
        values.put("contract.vin", new Value.Text("OTHER"));
        values.put("form.name", new Value.Text("Someone Else"));
        values.put("contract.signed-on", new Value.Day(TODAY.minusDays(90)));

        Decision decision =
                decide(SALE, values, Map.of("signed-by-both", new ModelAnswer.Unsure("model-unsure", null)));

        assertThat(decision.outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(decision.reasons()).containsExactly("The VIN differs.", "The seller is someone else.");
        assertThat(decision.escalations()).containsExactly(Escalation.ANY_UNSURE);
    }

    @Test
    void a_failed_admin_rule_goes_to_an_admin_with_its_reason() {
        Map<String, Value> values = good();
        values.put("contract.signed-on", new Value.Day(TODAY.minusDays(31)));

        Decision decision = decide(values);

        assertThat(decision.outcome()).isEqualTo(Outcome.WITH_ADMIN);
        assertThat(decision.reasons()).containsExactly("The sale was long ago.");
        assertThat(decision.escalations()).isEmpty();
    }

    @Test
    void names_in_another_order_are_unsure_and_go_to_an_admin() {
        Map<String, Value> values = good();
        values.put("contract.seller-name", new Value.Text("Popescu Ana"));

        Decision decision = decide(values);

        assertThat(decision.outcome()).isEqualTo(Outcome.WITH_ADMIN);
        assertThat(results(decision)).containsEntry("seller-name", Result.UNSURE);
        assertThat(decision.escalations()).containsExactly(Escalation.ANY_UNSURE);
        // An unsure rule's reason is worded as a failure: it isn't shown as one.
        assertThat(decision.reasons()).isEmpty();
    }

    @Test
    void a_field_not_read_leaves_its_rules_not_run() {
        Map<String, Value> values = good();
        values.remove("contract.vin");

        Decision decision = decide(values);

        assertThat(decision.outcome()).isEqualTo(Outcome.WITH_ADMIN);
        assertThat(decision.escalations()).containsExactly(Escalation.FIELD_NOT_READ);
        var vin = (RuleResult.Fixed) decision.results().getFirst();
        assertThat(vin.result()).isEqualTo(Result.NOT_RUN);
        assertThat(vin.missing()).containsExactly("contract.vin");
        assertThat(vin.values()).containsExactly(new Value.Text("WVWZZZ1JZXW000001"));
    }

    @Test
    void never_accepted_on_a_guess_even_without_escalations_listed() {
        CaseType lists_none = caseType(List.of());
        Map<String, Value> unsure = good();
        unsure.put("contract.seller-name", new Value.Text("Popescu Ana"));
        Map<String, Value> notRead = good();
        notRead.remove("contract.signed-on");

        assertThat(decide(lists_none, unsure, SIGNED_YES).outcome()).isEqualTo(Outcome.WITH_ADMIN);
        assertThat(decide(lists_none, notRead, SIGNED_YES).outcome()).isEqualTo(Outcome.WITH_ADMIN);
        assertThat(decide(lists_none, good(), Map.of()).outcome()).isEqualTo(Outcome.WITH_ADMIN);
    }

    @Test
    void a_field_no_rule_uses_counts_only_when_the_case_type_escalates_on_it() {
        Map<String, Value> values = good();
        values.remove("contract.notes");

        Decision listed = decide(values);
        Decision unlisted = decide(caseType(List.of(Escalation.ANY_UNSURE)), values, SIGNED_YES);

        assertThat(listed.outcome()).isEqualTo(Outcome.WITH_ADMIN);
        assertThat(listed.escalations()).containsExactly(Escalation.FIELD_NOT_READ);
        assertThat(unlisted.outcome()).isEqualTo(Outcome.ACCEPTED);
    }

    @Test
    void model_answers_pass_fail_or_are_unsure_and_a_missing_one_is_not_run() {
        var no = decide(SALE, good(), Map.of("signed-by-both", new ModelAnswer.Given(false, "one signature", 1)));
        var unsure = decide(SALE, good(), Map.of("signed-by-both", new ModelAnswer.Unsure("no-evidence", "none")));
        var missing = decide(SALE, good(), Map.of());

        assertThat(no.outcome()).isEqualTo(Outcome.WITH_ADMIN);
        assertThat(no.reasons()).containsExactly("It may not be signed.");
        assertThat(results(unsure)).containsEntry("signed-by-both", Result.UNSURE);
        assertThat(unsure.escalations()).containsExactly(Escalation.ANY_UNSURE);
        assertThat(results(missing)).containsEntry("signed-by-both", Result.NOT_RUN);
        assertThat(missing.escalations()).containsExactly(Escalation.FIELD_NOT_READ);
        var model = (RuleResult.Model) no.results().getLast();
        assertThat(model.document()).isEqualTo("contract");
        assertThat(model.answer()).isEqualTo(new ModelAnswer.Given(false, "one signature", 1));
    }

    @Test
    void today_is_a_fact() {
        assertThat(Facts.of(Map.of(), TODAY).value("today")).contains(new Value.Day(TODAY));
        assertThat(new Facts(Map.of("x", new Value.Amount(BigDecimal.ONE))).value("y"))
                .isEmpty();
    }
}
