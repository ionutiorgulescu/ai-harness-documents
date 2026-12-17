package lab.aidocuments.core.applications;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lab.aidocuments.core.applications.ApplicationCheck.Upload;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.DateLimit;
import lab.aidocuments.core.casetypes.DocumentType;
import lab.aidocuments.core.casetypes.Field;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class ApplicationCheckTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);
    private static final long MB = 1024L * 1024L;

    private static final DocumentType PASSPORT =
            new DocumentType("passport", "Passport", null, List.of("application/pdf", "image/png"), 2, List.of());
    private static final DocumentType LETTER =
            new DocumentType("letter", "Letter", null, List.of("application/pdf"), 1, List.of());

    private static final Field.Text NAME = new Field.Text("name", "Name", null, true, 2, 10, null, false);
    private static final Field.Text CODE =
            new Field.Text("code", "Code", "Three capital letters.", false, null, 200, "^[A-Z]{3}$", false);
    private static final Field.Text NOTES = new Field.Text("notes", "Notes", null, false, null, 200, null, true);
    private static final Field.Date BORN = new Field.Date(
            "born", "Born", null, true, new DateLimit.On(LocalDate.of(1900, 1, 1)), new DateLimit.Today());
    private static final Field.Date EXPIRES =
            new Field.Date("expires", "Expires", null, false, new DateLimit.Today(), null);
    private static final Field.Numeric PRICE =
            new Field.Numeric("price", "Price", null, true, BigDecimal.ONE, new BigDecimal("1000"), true, "RON");
    private static final Field.Numeric RATE = new Field.Numeric("rate", "Rate", null, false, null, null, false, null);
    private static final Field.Choice FUEL = new Field.Choice(
            "fuel",
            "Fuel",
            null,
            false,
            List.of(new Field.Option("petrol", "Petrol"), new Field.Option("diesel", "Diesel")));
    private static final Field.YesNo AGREE = new Field.YesNo("agree", "Agree", null, true);
    private static final Field.Email CONTACT = new Field.Email("contact", "Contact", null, false);

    private static final CaseType CASE_TYPE = new CaseType(
            "example",
            1,
            "Example",
            null,
            List.of(PASSPORT, LETTER),
            List.of(NAME, CODE, NOTES, BORN, EXPIRES, PRICE, RATE, FUEL, AGREE, CONTACT));

    private static FieldValue text(String text) {
        return new FieldValue.Text(text);
    }

    private static FieldValue amount(String number) {
        return new FieldValue.Amount(new BigDecimal(number));
    }

    /** Every required value, valid; tests change one thing at a time. */
    private static Map<String, FieldValue> valid() {
        Map<String, FieldValue> values = new LinkedHashMap<>();
        values.put("name", text("Ana Test"));
        values.put("born", text("1990-05-01"));
        values.put("price", amount("500"));
        values.put("agree", new FieldValue.YesNo(false)); // required means answered, not "yes"
        return values;
    }

    private static final List<Upload> FILES =
            List.of(new Upload("passport", MB, FileType.PNG), new Upload("letter", 1000, FileType.PDF));

    private static ApplicationCheck.Result check(Map<String, FieldValue> values) {
        return ApplicationCheck.of(CASE_TYPE, values, FILES, TODAY);
    }

    private static ApplicationCheck.Result check(List<Upload> uploads) {
        return ApplicationCheck.of(CASE_TYPE, valid(), uploads, TODAY);
    }

    private static ApplicationCheck.Result with(String field, @Nullable FieldValue value) {
        Map<String, FieldValue> values = valid();
        if (value == null) {
            values.remove(field);
        } else {
            values.put(field, value);
        }
        return check(values);
    }

    private static String problemWith(String field, @Nullable FieldValue value) {
        List<ApplicationProblem> problems = with(field, value).problems();
        assertThat(problems).hasSize(1);
        assertThat(problems.getFirst().at()).isEqualTo("values." + field);
        return problems.getFirst().message();
    }

    @Test
    void a_valid_application_has_no_problems_and_keeps_its_values() {
        ApplicationCheck.Result result = check(valid());

        assertThat(result.valid()).isTrue();
        assertThat(result.values()).isEqualTo(valid());
    }

    @Test
    void every_problem_is_reported_at_once() {
        Map<String, FieldValue> values = valid();
        values.remove("name");
        values.put("price", amount("0"));

        ApplicationCheck.Result result = ApplicationCheck.of(CASE_TYPE, values, List.of(), TODAY);

        assertThat(result.problems())
                .extracting(ApplicationProblem::at)
                .containsExactly("values.name", "values.price", "documents.passport", "documents.letter");
    }

    @Nested
    class Values {

        @Test
        void a_required_field_must_be_filled_in_and_blank_text_is_not_filled_in() {
            assertThat(problemWith("name", null)).isEqualTo("Fill this in.");
            assertThat(problemWith("name", text("   "))).isEqualTo("Fill this in.");
        }

        @Test
        void an_optional_field_left_blank_is_not_kept() {
            ApplicationCheck.Result result = with("notes", text(""));

            assertThat(result.valid()).isTrue();
            assertThat(result.values()).doesNotContainKey("notes");
        }

        @Test
        void a_field_the_form_lacks_is_refused() {
            assertThat(problemWith("colour", text("red"))).isEqualTo("This form has no such field.");
        }

        @Test
        void each_type_takes_its_own_kind_of_value() {
            assertThat(problemWith("name", amount("5"))).isEqualTo("Must be text.");
            assertThat(problemWith("price", text("500"))).isEqualTo("Must be a number.");
            assertThat(problemWith("agree", text("yes"))).isEqualTo("Must be yes or no.");
            assertThat(problemWith("born", new FieldValue.YesNo(true))).isEqualTo("Must be a date, as YYYY-MM-DD.");
            assertThat(problemWith("contact", amount("1"))).isEqualTo("Must be an email address.");
            assertThat(problemWith("name", new FieldValue.Other())).isEqualTo("Must be text.");
        }

        @Test
        void text_is_counted_in_characters_not_bytes() {
            assertThat(problemWith("name", text("A"))).isEqualTo("Must be at least 2 characters.");
            assertThat(problemWith("name", text("Abcdefghijk"))).isEqualTo("Must be at most 10 characters.");
            assertThat(with("name", text("Ștefănescu")).valid()).isTrue(); // 10 characters, 12 bytes
        }

        @Test
        void single_line_text_has_no_line_breaks() {
            assertThat(problemWith("name", text("Ana\nTest"))).isEqualTo("Must be on one line.");
            assertThat(with("notes", text("one\ntwo")).valid()).isTrue();
        }

        @Test
        void a_pattern_must_match_the_whole_value_and_the_help_explains_it() {
            assertThat(problemWith("code", text("ABCD")))
                    .isEqualTo("Isn't in the expected form. Three capital letters.");
            assertThat(with("code", text("ABC")).valid()).isTrue();
        }

        @Test
        void a_date_is_a_real_day_as_yyyy_mm_dd() {
            assertThat(problemWith("born", text("01.05.1990"))).isEqualTo("Must be a date, as YYYY-MM-DD.");
            assertThat(problemWith("born", text("1990-02-30"))).isEqualTo("Must be a date, as YYYY-MM-DD.");
        }

        @Test
        void date_limits_are_fixed_days_or_today() {
            assertThat(problemWith("born", text("1899-12-31"))).isEqualTo("Can't be before 1 January 1900.");
            assertThat(problemWith("born", text("2026-12-17"))).isEqualTo("Can't be in the future.");
            assertThat(with("born", text("2026-12-16")).valid()).isTrue(); // today itself is fine
            assertThat(problemWith("expires", text("2026-12-15"))).isEqualTo("Can't be in the past.");
        }

        @Test
        void a_number_keeps_to_its_limits_and_whole_numbers() {
            assertThat(problemWith("price", amount("0"))).isEqualTo("Must be at least 1.");
            assertThat(problemWith("price", amount("1000.5"))).isEqualTo("Must be a whole number.");
            assertThat(problemWith("price", amount("1001"))).isEqualTo("Must be at most 1000.");
            assertThat(with("price", amount("500.00")).valid()).isTrue(); // still a whole number
            assertThat(with("rate", amount("0.25")).valid()).isTrue();
        }

        @Test
        void a_choice_is_one_of_its_option_values() {
            assertThat(problemWith("fuel", text("Petrol"))).isEqualTo("Pick one of the options."); // a label
            assertThat(with("fuel", text("petrol")).valid()).isTrue();
        }

        @Test
        void an_email_looks_like_one() {
            assertThat(problemWith("contact", text("ana"))).isEqualTo("Must be an email address.");
            assertThat(problemWith("contact", text("ana @example.test"))).isEqualTo("Must be an email address.");
            assertThat(problemWith("contact", text("a".repeat(250) + "@x.ro"))).isEqualTo("Must be an email address.");
            assertThat(with("contact", text("ana@example.test")).valid()).isTrue();
        }
    }

    @Nested
    class Documents {

        private static String problemWith(List<Upload> uploads) {
            List<ApplicationProblem> problems = check(uploads).problems();
            assertThat(problems).hasSize(1);
            return problems.getFirst().at() + ": " + problems.getFirst().message();
        }

        private static final Upload LETTER_FILE = new Upload("letter", 1000, FileType.PDF);

        @Test
        void every_document_is_attached() {
            assertThat(problemWith(List.of(LETTER_FILE))).isEqualTo("documents.passport: Attach this document.");
        }

        @Test
        void a_document_takes_one_file() {
            assertThat(problemWith(List.of(
                            new Upload("passport", 10, FileType.PDF),
                            new Upload("passport", 10, FileType.PDF),
                            LETTER_FILE)))
                    .isEqualTo("documents.passport: Attach one file, not 2.");
        }

        @Test
        void a_file_for_a_document_the_form_lacks_is_refused() {
            assertThat(problemWith(List.of(
                            new Upload("passport", 10, FileType.PDF), LETTER_FILE, new Upload("cv", 10, FileType.PDF))))
                    .isEqualTo("documents.cv: This form asks for no such document.");
        }

        @Test
        void a_file_is_not_empty_and_within_its_documents_size() {
            assertThat(problemWith(List.of(new Upload("passport", 0, FileType.PDF), LETTER_FILE)))
                    .isEqualTo("documents.passport: The file is empty.");
            assertThat(problemWith(List.of(new Upload("passport", 2 * MB + 1, FileType.PDF), LETTER_FILE)))
                    .isEqualTo("documents.passport: Must be at most 2 MB.");
            assertThat(check(List.of(new Upload("passport", 2 * MB, FileType.PDF), LETTER_FILE))
                            .valid())
                    .isTrue();
        }

        @Test
        void a_file_is_of_a_type_its_document_accepts_as_judged_by_its_first_bytes() {
            assertThat(problemWith(List.of(new Upload("passport", 10, FileType.JPEG), LETTER_FILE)))
                    .isEqualTo("documents.passport: Must be a PDF or PNG.");
            assertThat(problemWith(List.of(new Upload("passport", 10, null), LETTER_FILE)))
                    .isEqualTo("documents.passport: Must be a PDF or PNG.");
            assertThat(problemWith(
                            List.of(new Upload("passport", 10, FileType.PDF), new Upload("letter", 10, FileType.PNG))))
                    .isEqualTo("documents.letter: Must be a PDF.");
        }
    }
}
