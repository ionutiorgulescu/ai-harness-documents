package lab.aidocuments.core.casetypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.jspecify.annotations.Nullable;

/**
 * The checks a JSON Schema can't express (ADR 0024): ids unique where they are looked up, limits
 * that agree with each other, patterns Java can compile. Run after the schema, on a case type the
 * schema accepted.
 */
public final class CaseTypeChecks {

    private CaseTypeChecks() {}

    /** Every problem in {@code caseType}; an empty list means it is valid. */
    public static List<Problem> of(CaseType caseType) {
        List<Problem> problems = new ArrayList<>();
        unique(caseType.documents(), DocumentType::id, "/documents", "document", problems);
        for (int d = 0; d < caseType.documents().size(); d++) {
            DocumentType document = caseType.documents().get(d);
            fields(document.read(), "/documents/" + d + "/read", problems);
        }
        fields(caseType.form(), "/form", problems);
        return List.copyOf(problems);
    }

    private static void fields(List<Field> fields, String path, List<Problem> problems) {
        unique(fields, Field::id, path, "field", problems);
        for (int i = 0; i < fields.size(); i++) {
            field(fields.get(i), path + "/" + i, problems);
        }
    }

    private static void field(Field field, String path, List<Problem> problems) {
        switch (field) {
            case Field.Text text -> {
                Integer minLength = text.minLength();
                if (minLength != null && minLength > text.maxLength()) {
                    problems.add(new Problem(path + "/minLength", "is more than maxLength (" + text.maxLength() + ")"));
                }
                String pattern = text.pattern();
                if (pattern != null) {
                    try {
                        Pattern.compile(pattern);
                    } catch (PatternSyntaxException e) {
                        problems.add(new Problem(
                                path + "/pattern", "not a valid regular expression in Java: " + e.getDescription()));
                    }
                }
            }
            case Field.Numeric number -> {
                BigDecimal min = number.min();
                BigDecimal max = number.max();
                if (min != null && max != null && min.compareTo(max) > 0) {
                    problems.add(new Problem(path + "/min", "is more than max (" + max + ")"));
                }
            }
            case Field.Date date -> {
                LocalDate min = fixed(date.min());
                LocalDate max = fixed(date.max());
                if (min != null && max != null && min.isAfter(max)) {
                    problems.add(new Problem(path + "/min", "is after max (" + max + ")"));
                }
            }
            case Field.Choice choice ->
                unique(choice.options(), Field.Option::value, path + "/options", "option", problems);
            case Field.YesNo _ -> {}
            case Field.Email _ -> {}
        }
    }

    private static @Nullable LocalDate fixed(@Nullable DateLimit limit) {
        return limit instanceof DateLimit.On on ? on.date() : null;
    }

    /** Ids are what rules and stored data refer to, so each may appear once in its list. */
    private static <T> void unique(
            List<T> items, Function<T, String> id, String path, String what, List<Problem> problems) {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            String value = id.apply(items.get(i));
            if (!seen.add(value)) {
                problems.add(new Problem(path + "/" + i, "another " + what + " already has the id \"" + value + "\""));
            }
        }
    }
}
