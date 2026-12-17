package lab.aidocuments.core.casetypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import lab.aidocuments.core.rules.FixedCheck;
import lab.aidocuments.core.rules.FixedChecks;
import lab.aidocuments.core.rules.Value;
import org.jspecify.annotations.Nullable;

/**
 * The checks a JSON Schema can't express (ADR 0024): ids unique where they are looked up, limits
 * that agree with each other, patterns Java can compile, and rules that name real checks, fields
 * and documents, with values of the kinds each check takes (ADR 0033). Run after the schema, on a
 * case type the schema accepted.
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
        rules(caseType, problems);
        return List.copyOf(problems);
    }

    private static void rules(CaseType caseType, List<Problem> problems) {
        Rules rules = caseType.rules();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < rules.fixed().size(); i++) {
            Rules.Fixed rule = rules.fixed().get(i);
            String path = "/rules/fixed/" + i;
            if (!ids.add(rule.id())) {
                problems.add(new Problem(path, "another rule already has the id \"" + rule.id() + "\""));
            }
            fixedRule(caseType, rule, path, problems);
        }
        for (int i = 0; i < rules.model().size(); i++) {
            Rules.Model rule = rules.model().get(i);
            String path = "/rules/model/" + i;
            if (!ids.add(rule.id())) {
                problems.add(new Problem(path, "another rule already has the id \"" + rule.id() + "\""));
            }
            if (document(caseType, rule.document()).isEmpty()) {
                problems.add(new Problem(path + "/document", "no document \"" + rule.document() + "\""));
            }
        }
    }

    private static void fixedRule(CaseType caseType, Rules.Fixed rule, String path, List<Problem> problems) {
        Optional<FixedCheck> found = FixedChecks.named(rule.check());
        if (found.isEmpty()) {
            problems.add(new Problem(
                    path + "/check",
                    "no fixed check named \"" + rule.check() + "\" (there are: "
                            + String.join(", ", FixedChecks.names()) + ")"));
            return;
        }
        FixedCheck check = found.get();
        String name = "\"" + check.name() + "\"";
        if (rule.fields().size() != check.takes().size()) {
            problems.add(new Problem(
                    path + "/fields",
                    name + " takes " + check.takes().size() + " fields, not "
                            + rule.fields().size()));
        } else {
            for (int f = 0; f < rule.fields().size(); f++) {
                String reference = rule.fields().get(f);
                String at = path + "/fields/" + f;
                Value.Kind wanted = check.takes().get(f);
                String kind = kindOf(caseType, reference, at, problems);
                if (kind != null && !kind.equals(wanted.toString())) {
                    problems.add(new Problem(
                            at, name + " takes a " + wanted + " here, but \"" + reference + "\" is a " + kind));
                }
            }
        }
        if (check.usesDays() && rule.days() == null) {
            problems.add(new Problem(path, "missing \"days\" (" + name + " needs it)"));
        }
        if (!check.usesDays() && rule.days() != null) {
            problems.add(new Problem(path + "/days", "not used by " + name));
        }
        if (check.usesMax() && rule.max() == null) {
            problems.add(new Problem(path, "missing \"max\" (" + name + " needs it)"));
        }
        if (!check.usesMax() && rule.max() != null) {
            problems.add(new Problem(path + "/max", "not used by " + name));
        }
    }

    /** The kind of value {@code reference} names, or null (with a problem) if it names nothing. */
    private static @Nullable String kindOf(CaseType caseType, String reference, String at, List<Problem> problems) {
        if (reference.equals("today")) {
            return Value.Kind.DATE.toString();
        }
        int dot = reference.indexOf('.');
        String owner = reference.substring(0, dot);
        String fieldId = reference.substring(dot + 1);
        List<Field> fields;
        String where;
        if (owner.equals("form")) {
            fields = caseType.form();
            where = "in the form";
        } else {
            Optional<DocumentType> document = document(caseType, owner);
            if (document.isEmpty()) {
                problems.add(new Problem(at, "no document \"" + owner + "\""));
                return null;
            }
            fields = document.get().read();
            where = "read from \"" + owner + "\"";
        }
        Optional<Field> field =
                fields.stream().filter(f -> f.id().equals(fieldId)).findFirst();
        if (field.isEmpty()) {
            problems.add(new Problem(at, "no field \"" + fieldId + "\" " + where));
            return null;
        }
        return switch (field.get()) {
            case Field.Text _, Field.Email _, Field.Choice _ -> Value.Kind.TEXT.toString();
            case Field.Numeric _ -> Value.Kind.NUMBER.toString();
            case Field.Date _ -> Value.Kind.DATE.toString();
            case Field.YesNo _ -> "yes-no";
        };
    }

    private static Optional<DocumentType> document(CaseType caseType, String id) {
        return caseType.documents().stream().filter(d -> d.id().equals(id)).findFirst();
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
