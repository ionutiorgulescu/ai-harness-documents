package lab.aidocuments.core.casetypes;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseTypeChecksTest {

    private static final DocumentType DOCUMENT =
            new DocumentType("doc", "A document", null, List.of("application/pdf"), 5, List.of());

    private static CaseType withForm(Field... fields) {
        return new CaseType("example", 1, "Example", null, List.of(DOCUMENT), List.of(fields));
    }

    private static Field.Text text(String id) {
        return new Field.Text(id, "Label", null, true, null, 200, null, false);
    }

    @Test
    void a_valid_case_type_has_no_problems() {
        assertThat(CaseTypeChecks.of(withForm(text("a"), text("b")))).isEmpty();
    }

    @Test
    void ids_are_unique_in_each_list() {
        var twoDocuments =
                new CaseType("example", 1, "Example", null, List.of(DOCUMENT, DOCUMENT), List.of(text("a"), text("a")));
        assertThat(CaseTypeChecks.of(twoDocuments))
                .containsExactly(
                        new Problem("/documents/1", "another document already has the id \"doc\""),
                        new Problem("/form/1", "another field already has the id \"a\""));
    }

    @Test
    void the_same_id_in_the_form_and_in_a_document_is_fine() {
        // A VIN typed in the form and the VIN read from the contract: compared by a rule later.
        var reading = new DocumentType("doc", "A document", null, List.of("application/pdf"), 5, List.of(text("vin")));
        var caseType = new CaseType("example", 1, "Example", null, List.of(reading), List.of(text("vin")));
        assertThat(CaseTypeChecks.of(caseType)).isEmpty();
    }

    @Test
    void limits_agree_with_each_other() {
        var text = new Field.Text("t", "T", null, true, 10, 5, null, false);
        var number = new Field.Numeric("n", "N", null, true, BigDecimal.TEN, BigDecimal.ONE, false, null);
        var date = new Field.Date(
                "d",
                "D",
                null,
                true,
                new DateLimit.On(LocalDate.of(2026, 2, 1)),
                new DateLimit.On(LocalDate.of(2026, 1, 1)));
        assertThat(CaseTypeChecks.of(withForm(text, number, date)))
                .extracting(Problem::path)
                .containsExactly("/form/0/minLength", "/form/1/min", "/form/2/min");
    }

    @Test
    void a_limit_of_today_is_never_compared() {
        var date =
                new Field.Date("d", "D", null, true, new DateLimit.On(LocalDate.of(2999, 1, 1)), new DateLimit.Today());
        assertThat(CaseTypeChecks.of(withForm(date))).isEmpty();
    }

    @Test
    void a_pattern_must_compile_in_java() {
        var field = new Field.Text("t", "T", null, true, null, 200, "[A-Z", false);
        assertThat(CaseTypeChecks.of(withForm(field)))
                .singleElement()
                .satisfies(p -> assertThat(p.path()).isEqualTo("/form/0/pattern"));
    }

    @Test
    void choice_values_are_unique() {
        var choice = new Field.Choice(
                "c", "C", null, true, List.of(new Field.Option("a", "A"), new Field.Option("a", "Again")));
        assertThat(CaseTypeChecks.of(withForm(choice)))
                .extracting(Problem::path)
                .containsExactly("/form/0/options/1");
    }

    @Test
    void fields_read_from_documents_are_checked_too() {
        var reading = new DocumentType(
                "doc", "A document", null, List.of("application/pdf"), 5, List.of(text("x"), text("x")));
        var caseType = new CaseType("example", 1, "Example", null, List.of(reading), List.of());
        assertThat(CaseTypeChecks.of(caseType)).extracting(Problem::path).containsExactly("/documents/0/read/1");
    }
}
