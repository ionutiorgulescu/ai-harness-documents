package lab.aidocuments.core.rules;

import static lab.aidocuments.core.rules.Value.Kind.DATE;
import static lab.aidocuments.core.rules.Value.Kind.NUMBER;
import static lab.aidocuments.core.rules.Value.Kind.TEXT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Every fixed check a case type may name (ADR 0005, 0033). The names are part of the case-type
 * format: never rename or change one that a published version uses; add a new one instead.
 */
public final class FixedChecks {

    private static final Pattern SPACES = Pattern.compile("\\s+");

    private static final List<FixedCheck> ALL = List.of(
            new FixedCheck("valid-cnp", List.of(TEXT), false, false, (v, a) -> verdict(Cnp.valid(text(v, 0)))),
            new FixedCheck(
                    "same-text",
                    List.of(TEXT, TEXT),
                    false,
                    false,
                    (v, a) -> verdict(plain(text(v, 0)).equals(plain(text(v, 1))))),
            new FixedCheck(
                    "same-number",
                    List.of(NUMBER, NUMBER),
                    false,
                    false,
                    (v, a) -> verdict(number(v, 0).compareTo(number(v, 1)) == 0)),
            new FixedCheck(
                    "same-date",
                    List.of(DATE, DATE),
                    false,
                    false,
                    (v, a) -> verdict(day(v, 0).isEqual(day(v, 1)))),
            new FixedCheck(
                    "same-name", List.of(TEXT, TEXT), false, false, (v, a) -> Names.same(text(v, 0), text(v, 1))),
            new FixedCheck(
                    "different-name",
                    List.of(TEXT, TEXT),
                    false,
                    false,
                    (v, a) -> verdict(Names.same(text(v, 0), text(v, 1)) == Verdict.FAIL)),
            new FixedCheck(
                    "not-before",
                    List.of(DATE, DATE),
                    false,
                    false,
                    (v, a) -> verdict(!day(v, 0).isBefore(day(v, 1)))),
            new FixedCheck("within-days-before", List.of(DATE, DATE), true, false, FixedChecks::withinDaysBefore),
            new FixedCheck(
                    "at-most",
                    List.of(NUMBER),
                    false,
                    true,
                    (v, a) -> verdict(number(v, 0).compareTo(Objects.requireNonNull(a.max())) <= 0)));

    private static final Map<String, FixedCheck> BY_NAME =
            ALL.stream().collect(Collectors.toUnmodifiableMap(FixedCheck::name, Function.identity()));

    private FixedChecks() {}

    public static Optional<FixedCheck> named(String name) {
        return Optional.ofNullable(BY_NAME.get(name));
    }

    /** The names, in the order above, for messages that list them. */
    public static List<String> names() {
        return ALL.stream().map(FixedCheck::name).toList();
    }

    // The first date is on or before the second, at most `days` days before it.
    private static Verdict withinDaysBefore(List<Value> values, FixedCheck.Arguments arguments) {
        long apart = ChronoUnit.DAYS.between(day(values, 0), day(values, 1));
        return verdict(apart >= 0 && apart <= Objects.requireNonNull(arguments.days()));
    }

    // Identifiers such as a VIN or a CNP: case and spacing never matter.
    private static String plain(String text) {
        return SPACES.matcher(text).replaceAll("").toUpperCase(Locale.ROOT);
    }

    private static Verdict verdict(boolean passes) {
        return passes ? Verdict.PASS : Verdict.FAIL;
    }

    private static String text(List<Value> values, int index) {
        return ((Value.Text) values.get(index)).text();
    }

    private static BigDecimal number(List<Value> values, int index) {
        return ((Value.Amount) values.get(index)).amount();
    }

    private static LocalDate day(List<Value> values, int index) {
        return ((Value.Day) values.get(index)).day();
    }
}
