package lab.aidocuments.app.casetypes;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.util.List;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.DateLimit;
import lab.aidocuments.core.casetypes.DocumentType;
import lab.aidocuments.core.casetypes.Field;
import org.jspecify.annotations.Nullable;

/**
 * Case types as the API returns them: the shape of their files, with every default filled in, as
 * {@code contracts/api.openapi.yaml} describes. Absent optional values are left out, not null.
 */
final class CaseTypeViews {

    private CaseTypeViews() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Summary(
            String id, int version, String title, @Nullable String description) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Full(
            String id,
            int version,
            String title,
            @Nullable String description,
            List<Document> documents,
            List<FieldView> form) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Document(
            String id, String title, @Nullable String help, List<String> accept, int maxSizeMb, List<FieldView> read) {}

    /** One field; Jackson writes each record's own components, {@code type} first. */
    sealed interface FieldView {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record TextView(
            String type,
            String id,
            String label,
            @Nullable String help,
            boolean required,
            @Nullable Integer minLength,
            int maxLength,
            @Nullable String pattern,
            boolean multiline)
            implements FieldView {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record DateView(
            String type,
            String id,
            String label,
            @Nullable String help,
            boolean required,
            @Nullable String min,
            @Nullable String max)
            implements FieldView {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record NumberView(
            String type,
            String id,
            String label,
            @Nullable String help,
            boolean required,
            @Nullable BigDecimal min,
            @Nullable BigDecimal max,
            boolean integer,
            @Nullable String unit)
            implements FieldView {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ChoiceView(
            String type, String id, String label, @Nullable String help, boolean required, List<Option> options)
            implements FieldView {}

    record Option(String value, String label) {}

    /** Yes-no and email fields: no limits of their own. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record PlainView(
            String type, String id, String label, @Nullable String help, boolean required) implements FieldView {}

    static Summary summary(CaseType caseType) {
        return new Summary(caseType.id(), caseType.version(), caseType.title(), caseType.description());
    }

    static Full full(CaseType caseType) {
        return new Full(
                caseType.id(),
                caseType.version(),
                caseType.title(),
                caseType.description(),
                caseType.documents().stream().map(CaseTypeViews::document).toList(),
                fields(caseType.form()));
    }

    private static Document document(DocumentType document) {
        return new Document(
                document.id(),
                document.title(),
                document.help(),
                document.accept(),
                document.maxSizeMb(),
                fields(document.read()));
    }

    private static List<FieldView> fields(List<Field> fields) {
        return fields.stream().map(CaseTypeViews::field).toList();
    }

    private static FieldView field(Field field) {
        return switch (field) {
            case Field.Text f ->
                new TextView(
                        "text",
                        f.id(),
                        f.label(),
                        f.help(),
                        f.required(),
                        f.minLength(),
                        f.maxLength(),
                        f.pattern(),
                        f.multiline());
            case Field.Date f ->
                new DateView("date", f.id(), f.label(), f.help(), f.required(), date(f.min()), date(f.max()));
            case Field.Numeric f ->
                new NumberView(
                        "number", f.id(), f.label(), f.help(), f.required(), f.min(), f.max(), f.integer(), f.unit());
            case Field.Choice f ->
                new ChoiceView(
                        "choice",
                        f.id(),
                        f.label(),
                        f.help(),
                        f.required(),
                        f.options().stream()
                                .map(o -> new Option(o.value(), o.label()))
                                .toList());
            case Field.YesNo f -> new PlainView("yes-no", f.id(), f.label(), f.help(), f.required());
            case Field.Email f -> new PlainView("email", f.id(), f.label(), f.help(), f.required());
        };
    }

    private static @Nullable String date(@Nullable DateLimit limit) {
        return switch (limit) {
            case null -> null;
            case DateLimit.Today _ -> "today";
            case DateLimit.On on -> on.date().toString();
        };
    }
}
