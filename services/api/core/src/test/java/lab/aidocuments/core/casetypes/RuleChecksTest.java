package lab.aidocuments.core.casetypes;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** The rule checks in {@link CaseTypeChecks}: every rule names real things, of the right kinds. */
class RuleChecksTest {

    private static final DocumentType CARD = new DocumentType(
            "card",
            "A card",
            null,
            List.of("application/pdf"),
            5,
            List.of(
                    new Field.Text("name", "Name", null, true, null, 200, null, false),
                    new Field.Date("expires", "Expires", null, true, null, null)));

    private static final List<Field> FORM = List.of(
            new Field.Text("name", "Name", null, true, null, 200, null, false),
            new Field.Numeric("price", "Price", null, true, null, null, true, null),
            new Field.YesNo("agree", "Agree", null, true));

    private static Rules.Fixed fixed(String id, String check, List<String> fields) {
        return fixed(id, check, fields, null, null);
    }

    private static Rules.Fixed fixed(
            String id, String check, List<String> fields, @Nullable Integer days, @Nullable BigDecimal max) {
        return new Rules.Fixed(id, check, fields, days, max, Rules.IfFails.REJECT, "Reason.");
    }

    private static Rules.Model model(String id, String document) {
        return new Rules.Model(id, document, "Is it signed?", Rules.IfFails.ADMIN, "Reason.");
    }

    private static List<Problem> problems(List<Rules.Fixed> fixed, List<Rules.Model> model) {
        var caseType =
                new CaseType("example", 1, "Example", null, List.of(CARD), FORM, new Rules(fixed, model, List.of()));
        return CaseTypeChecks.of(caseType);
    }

    @Test
    void rules_that_name_real_things_of_the_right_kinds_have_no_problems() {
        assertThat(problems(
                        List.of(
                                fixed("names", "same-name", List.of("form.name", "card.name")),
                                fixed("in-date", "not-before", List.of("card.expires", "today")),
                                fixed("recent", "within-days-before", List.of("card.expires", "today"), 30, null),
                                fixed("cheap", "at-most", List.of("form.price"), null, BigDecimal.TEN)),
                        List.of(model("signed", "card"))))
                .isEmpty();
    }

    @Test
    void a_check_must_exist() {
        assertThat(problems(List.of(fixed("a", "same-colour", List.of("form.name"))), List.of()))
                .singleElement()
                .satisfies(p -> {
                    assertThat(p.path()).isEqualTo("/rules/fixed/0/check");
                    assertThat(p.message()).startsWith("no fixed check named \"same-colour\" (there are: valid-cnp,");
                });
    }

    @Test
    void a_check_gets_as_many_fields_as_it_takes() {
        assertThat(problems(List.of(fixed("a", "same-name", List.of("form.name"))), List.of()))
                .containsExactly(new Problem("/rules/fixed/0/fields", "\"same-name\" takes 2 fields, not 1"));
    }

    @Test
    void every_field_and_document_named_exists() {
        assertThat(problems(
                        List.of(
                                fixed("a", "same-name", List.of("form.surname", "passport.name")),
                                fixed("b", "same-name", List.of("form.name", "card.surname"))),
                        List.of(model("c", "passport"))))
                .containsExactly(
                        new Problem("/rules/fixed/0/fields/0", "no field \"surname\" in the form"),
                        new Problem("/rules/fixed/0/fields/1", "no document \"passport\""),
                        new Problem("/rules/fixed/1/fields/1", "no field \"surname\" read from \"card\""),
                        new Problem("/rules/model/0/document", "no document \"passport\""));
    }

    @Test
    void each_field_is_of_the_kind_the_check_takes() {
        assertThat(problems(
                        List.of(
                                fixed("a", "same-date", List.of("form.price", "today")),
                                fixed("b", "valid-cnp", List.of("form.agree"))),
                        List.of()))
                .containsExactly(
                        new Problem(
                                "/rules/fixed/0/fields/0",
                                "\"same-date\" takes a date here, but \"form.price\" is a number"),
                        new Problem(
                                "/rules/fixed/1/fields/0",
                                "\"valid-cnp\" takes a text here, but \"form.agree\" is a yes-no"));
    }

    @Test
    void days_and_max_are_given_exactly_when_the_check_uses_them() {
        assertThat(problems(
                        List.of(
                                fixed("a", "within-days-before", List.of("card.expires", "today")),
                                fixed("b", "at-most", List.of("form.price")),
                                fixed("c", "same-name", List.of("form.name", "card.name"), 30, BigDecimal.ONE)),
                        List.of()))
                .containsExactly(
                        new Problem("/rules/fixed/0", "missing \"days\" (\"within-days-before\" needs it)"),
                        new Problem("/rules/fixed/1", "missing \"max\" (\"at-most\" needs it)"),
                        new Problem("/rules/fixed/2/days", "not used by \"same-name\""),
                        new Problem("/rules/fixed/2/max", "not used by \"same-name\""));
    }

    @Test
    void rule_ids_are_unique_across_kinds() {
        assertThat(problems(
                        List.of(fixed("same", "same-name", List.of("form.name", "card.name"))),
                        List.of(model("same", "card"))))
                .containsExactly(new Problem("/rules/model/0", "another rule already has the id \"same\""));
    }
}
