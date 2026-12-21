package lab.aidocuments.core.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FixedChecksTest {

    private static Verdict run(String check, FixedCheck.Arguments arguments, Value... values) {
        return FixedChecks.named(check).orElseThrow().run(List.of(values), arguments);
    }

    private static Verdict run(String check, Value... values) {
        return run(check, FixedCheck.Arguments.NONE, values);
    }

    private static Value text(String text) {
        return new Value.Text(text);
    }

    private static Value number(String number) {
        return new Value.Amount(new BigDecimal(number));
    }

    private static Value day(String day) {
        return new Value.Day(LocalDate.parse(day));
    }

    // Synthetic codes, made with the check-digit formula; none belongs to anyone we know of.
    @ParameterizedTest
    @CsvSource({
        "1900101400012, PASS, a valid code",
        "1900101400081, PASS, a remainder of 10 gives a check digit of 1",
        "7000229400039, PASS, a resident's code: 29 February 2000 exists",
        "1900101400013, FAIL, a wrong check digit",
        "1900230400044, FAIL, 30 February",
        "6010229400027, FAIL, 29 February 2001",
        "0900101400010, FAIL, a first digit of 0",
        "190010140001, FAIL, twelve digits",
        "19001014000A2, FAIL, a letter",
    })
    void valid_cnp(String cnp, Verdict expected, String why) {
        assertThat(run("valid-cnp", text(cnp))).as(why).isEqualTo(expected);
    }

    @Test
    void same_text_ignores_case_and_spacing() {
        assertThat(run("same-text", text("wvw zzz 1jz xw000001"), text("WVWZZZ1JZXW000001")))
                .isEqualTo(Verdict.PASS);
        assertThat(run("same-text", text("WVWZZZ1JZXW000001"), text("WVWZZZ1JZXW000002")))
                .isEqualTo(Verdict.FAIL);
    }

    @Test
    void same_number_compares_values_not_scale() {
        assertThat(run("same-number", number("25000"), number("25000.00"))).isEqualTo(Verdict.PASS);
        assertThat(run("same-number", number("25000"), number("25001"))).isEqualTo(Verdict.FAIL);
    }

    @Test
    void same_date() {
        assertThat(run("same-date", day("2026-12-01"), day("2026-12-01"))).isEqualTo(Verdict.PASS);
        assertThat(run("same-date", day("2026-12-01"), day("2026-12-02"))).isEqualTo(Verdict.FAIL);
    }

    @ParameterizedTest
    @CsvSource({
        "Ștefan Popescu, STEFAN POPESCU, PASS, case and diacritics",
        "Ştefan Popescu, Ștefan Popescu, PASS, cedilla and comma below",
        "Ana-Maria  Ionescu, ana maria ionescu, PASS, hyphens and spacing",
        "Popescu Ștefan, Ștefan Popescu, PASS, the same words in another order (ADR 0042)",
        "Ștefan Popescu, Ștefan Ionescu, FAIL, a different word",
        "Ștefan Popescu, Ștefan, FAIL, a missing word",
        "' ', Ștefan, FAIL, a blank name",
    })
    void same_name(String first, String second, Verdict expected, String why) {
        assertThat(run("same-name", text(first), text(second))).as(why).isEqualTo(expected);
    }

    @Test
    void different_name_fails_for_the_same_person_in_any_order() {
        assertThat(run("different-name", text("Ana Pop"), text("Ion Pop"))).isEqualTo(Verdict.PASS);
        assertThat(run("different-name", text("Ana Pop"), text("ANA POP"))).isEqualTo(Verdict.FAIL);
        assertThat(run("different-name", text("Ana Pop"), text("Pop Ana"))).isEqualTo(Verdict.FAIL);
    }

    @Test
    void not_before_allows_the_same_day() {
        assertThat(run("not-before", day("2027-01-01"), day("2026-12-17"))).isEqualTo(Verdict.PASS);
        assertThat(run("not-before", day("2026-12-17"), day("2026-12-17"))).isEqualTo(Verdict.PASS);
        assertThat(run("not-before", day("2026-12-16"), day("2026-12-17"))).isEqualTo(Verdict.FAIL);
    }

    @ParameterizedTest
    @CsvSource({
        "2026-11-17, 2026-12-17, PASS, exactly 30 days before",
        "2026-12-17, 2026-12-17, PASS, the same day",
        "2026-11-16, 2026-12-17, FAIL, 31 days before",
        "2026-12-18, 2026-12-17, FAIL, after, not before",
    })
    void within_days_before(String first, String second, Verdict expected, String why) {
        var thirtyDays = new FixedCheck.Arguments(30, null);
        assertThat(run("within-days-before", thirtyDays, day(first), day(second)))
                .as(why)
                .isEqualTo(expected);
    }

    @Test
    void at_most_allows_the_limit() {
        var zero = new FixedCheck.Arguments(null, BigDecimal.ZERO);
        assertThat(run("at-most", zero, number("0"))).isEqualTo(Verdict.PASS);
        assertThat(run("at-most", zero, number("0.01"))).isEqualTo(Verdict.FAIL);
    }

    @Test
    void values_of_the_wrong_kind_are_a_bug_not_a_verdict() {
        assertThatThrownBy(() -> run("same-date", day("2026-12-17"), text("2026-12-17")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("same-date takes a date as value 2, not a text");
        assertThatThrownBy(() -> run("at-most", number("1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("at-most needs a max");
    }

    @Test
    void every_name_is_unique_and_found() {
        assertThat(FixedChecks.names()).doesNotHaveDuplicates();
        assertThat(FixedChecks.names())
                .allSatisfy(name -> assertThat(FixedChecks.named(name)).isPresent());
        assertThat(FixedChecks.named("no-such-check")).isEmpty();
    }
}
