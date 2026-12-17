package lab.aidocuments.core.applications;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.DateLimit;
import lab.aidocuments.core.casetypes.DocumentType;
import lab.aidocuments.core.casetypes.Field;
import org.jspecify.annotations.Nullable;

/**
 * Checks an application against the case-type version it was sent with: each value against its
 * field's type and limits, each document present once, of an accepted type and size (ADR 0027).
 * Every problem is reported at once, so the applicant fixes everything in one go. Generic: it
 * knows field types and documents, never a particular case type.
 */
public final class ApplicationCheck {

    private static final long MEGABYTE = 1024L * 1024L;
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH);
    // One @, something on each side, a dot in the domain, no spaces. The real check is the inbox.
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final int EMAIL_MAX = 254;
    private static final String DATE = "Must be a date, as YYYY-MM-DD.";
    private static final String EMAIL_PROBLEM = "Must be an email address.";

    private ApplicationCheck() {}

    /** A file as received: which document it is, its size, and its type from its first bytes. */
    public record Upload(
            String documentId, long sizeBytes, @Nullable FileType type) {}

    /**
     * The problems, and the values to store: the sent values, with blank text left out (an
     * optional field left empty is not given).
     */
    public record Result(List<ApplicationProblem> problems, Map<String, FieldValue> values) {

        public Result {
            problems = List.copyOf(problems);
            values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        }

        public boolean valid() {
            return problems.isEmpty();
        }
    }

    /** {@code today} is the applicant's day, for limits such as "not in the future". */
    public static Result of(CaseType caseType, Map<String, FieldValue> values, List<Upload> uploads, LocalDate today) {
        List<ApplicationProblem> problems = new ArrayList<>();
        Map<String, FieldValue> given = given(values);
        Map<String, FieldValue> kept = new LinkedHashMap<>();
        Set<String> known = new HashSet<>();

        for (Field field : caseType.form()) {
            known.add(field.id());
            FieldValue value = given.get(field.id());
            if (value == null) {
                if (field.required()) {
                    problems.add(ApplicationProblem.value(field.id(), "Fill this in."));
                }
                continue;
            }
            String problem = problem(field, value, today);
            if (problem == null) {
                kept.put(field.id(), value);
            } else {
                problems.add(ApplicationProblem.value(field.id(), problem));
            }
        }
        for (String id : given.keySet()) {
            if (!known.contains(id)) {
                problems.add(ApplicationProblem.value(id, "This form has no such field."));
            }
        }

        documents(caseType.documents(), uploads, problems);
        return new Result(problems, kept);
    }

    /** The values actually given: blank text counts as not filled in. */
    private static Map<String, FieldValue> given(Map<String, FieldValue> values) {
        Map<String, FieldValue> given = new LinkedHashMap<>();
        values.forEach((id, value) -> {
            if (!(value instanceof FieldValue.Text text && text.text().isBlank())) {
                given.put(id, value);
            }
        });
        return given;
    }

    /** What is wrong with {@code value} for {@code field}, or {@code null} if nothing. */
    private static @Nullable String problem(Field field, FieldValue value, LocalDate today) {
        return switch (field) {
            case Field.Text text -> value instanceof FieldValue.Text given ? text(text, given.text()) : "Must be text.";
            case Field.Date date -> value instanceof FieldValue.Text given ? date(date, given.text(), today) : DATE;
            case Field.Numeric number ->
                value instanceof FieldValue.Amount given ? number(number, given.amount()) : "Must be a number.";
            case Field.Choice choice ->
                value instanceof FieldValue.Text given
                                && choice.options().stream()
                                        .anyMatch(o -> o.value().equals(given.text()))
                        ? null
                        : "Pick one of the options.";
            case Field.YesNo _ -> value instanceof FieldValue.YesNo ? null : "Must be yes or no.";
            case Field.Email _ -> value instanceof FieldValue.Text given ? email(given.text()) : EMAIL_PROBLEM;
        };
    }

    private static @Nullable String text(Field.Text field, String text) {
        int length = text.codePointCount(0, text.length());
        Integer minLength = field.minLength();
        if (minLength != null && length < minLength) {
            return "Must be at least " + minLength + " characters.";
        }
        if (length > field.maxLength()) {
            return "Must be at most " + field.maxLength() + " characters.";
        }
        if (!field.multiline() && (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0)) {
            return "Must be on one line.";
        }
        String pattern = field.pattern();
        if (pattern != null && !Pattern.compile(pattern).matcher(text).matches()) {
            return "Isn't in the expected form." + (field.help() == null ? "" : " " + field.help());
        }
        return null;
    }

    private static @Nullable String date(Field.Date field, String text, LocalDate today) {
        LocalDate date;
        try {
            date = LocalDate.parse(text); // strict ISO: YYYY-MM-DD, a real day
        } catch (DateTimeParseException e) {
            return DATE;
        }
        DateLimit min = field.min();
        if (min != null && date.isBefore(day(min, today))) {
            return min instanceof DateLimit.Today
                    ? "Can't be in the past."
                    : "Can't be before " + SHOWN.format(day(min, today)) + ".";
        }
        DateLimit max = field.max();
        if (max != null && date.isAfter(day(max, today))) {
            return max instanceof DateLimit.Today
                    ? "Can't be in the future."
                    : "Can't be after " + SHOWN.format(day(max, today)) + ".";
        }
        return null;
    }

    private static LocalDate day(DateLimit limit, LocalDate today) {
        return switch (limit) {
            case DateLimit.Today _ -> today;
            case DateLimit.On on -> on.date();
        };
    }

    private static @Nullable String number(Field.Numeric field, BigDecimal number) {
        if (field.integer() && number.stripTrailingZeros().scale() > 0) {
            return "Must be a whole number.";
        }
        BigDecimal min = field.min();
        if (min != null && number.compareTo(min) < 0) {
            return "Must be at least " + min.toPlainString() + ".";
        }
        BigDecimal max = field.max();
        if (max != null && number.compareTo(max) > 0) {
            return "Must be at most " + max.toPlainString() + ".";
        }
        return null;
    }

    private static @Nullable String email(String text) {
        return text.length() <= EMAIL_MAX && EMAIL.matcher(text).matches() ? null : EMAIL_PROBLEM;
    }

    /** Every document once, of an accepted type and size; no files for documents the form lacks. */
    private static void documents(
            List<DocumentType> documents, List<Upload> uploads, List<ApplicationProblem> problems) {
        Map<String, List<Upload>> byDocument = new HashMap<>();
        for (Upload upload : uploads) {
            byDocument
                    .computeIfAbsent(upload.documentId(), id -> new ArrayList<>())
                    .add(upload);
        }
        Set<String> known = new HashSet<>();
        for (DocumentType document : documents) {
            known.add(document.id());
            List<Upload> files = byDocument.getOrDefault(document.id(), List.of());
            if (files.isEmpty()) {
                problems.add(ApplicationProblem.document(document.id(), "Attach this document."));
            } else if (files.size() > 1) {
                problems.add(ApplicationProblem.document(document.id(), "Attach one file, not " + files.size() + "."));
            } else {
                String problem = file(document, files.getFirst());
                if (problem != null) {
                    problems.add(ApplicationProblem.document(document.id(), problem));
                }
            }
        }
        for (String id : byDocument.keySet().stream().sorted().toList()) {
            if (!known.contains(id)) {
                problems.add(ApplicationProblem.document(id, "This form asks for no such document."));
            }
        }
    }

    private static @Nullable String file(DocumentType document, Upload upload) {
        if (upload.sizeBytes() == 0) {
            return "The file is empty.";
        }
        if (upload.sizeBytes() > document.maxSizeMb() * MEGABYTE) {
            return "Must be at most " + document.maxSizeMb() + " MB.";
        }
        FileType type = upload.type();
        if (type == null || !document.accept().contains(type.mediaType())) {
            return "Must be " + accepted(document) + ".";
        }
        return null;
    }

    /** "a PDF", "a PDF or PNG", "a PDF, JPEG or PNG". */
    private static String accepted(DocumentType document) {
        List<String> labels = new ArrayList<>();
        for (String mediaType : document.accept()) {
            FileType type = FileType.ofMediaType(mediaType);
            if (type != null) {
                labels.add(type.label());
            }
        }
        if (labels.size() <= 1) {
            return "a " + String.join("", labels);
        }
        return "a " + String.join(", ", labels.subList(0, labels.size() - 1)) + " or " + labels.getLast();
    }
}
