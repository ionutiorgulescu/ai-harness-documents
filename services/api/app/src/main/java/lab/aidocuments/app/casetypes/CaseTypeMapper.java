package lab.aidocuments.app.casetypes;

import java.math.BigDecimal;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.DateLimit;
import lab.aidocuments.core.casetypes.DocumentType;
import lab.aidocuments.core.casetypes.Field;
import lab.aidocuments.core.casetypes.Problem;
import lab.aidocuments.core.casetypes.Rules;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Turns a case type the schema has accepted into core's records, applying the schema's defaults.
 * The schema has already checked every shape, so this only reads; the one thing it can still find
 * is a date that matches the pattern but doesn't exist, such as 2026-02-30.
 */
final class CaseTypeMapper {

    private CaseTypeMapper() {}

    record Mapped(@Nullable CaseType caseType, List<Problem> problems) {}

    static Mapped map(JsonNode root) {
        List<Problem> problems = new ArrayList<>();
        List<DocumentType> documents = new ArrayList<>();
        JsonNode documentNodes = root.path("documents");
        for (int d = 0; d < documentNodes.size(); d++) {
            JsonNode document = documentNodes.get(d);
            List<String> accept = new ArrayList<>();
            document.path("accept").forEach(type -> accept.add(type.asString()));
            documents.add(new DocumentType(
                    document.get("id").asString(),
                    document.get("title").asString(),
                    text(document, "help"),
                    accept,
                    document.get("maxSizeMb").asInt(),
                    fields(document.path("read"), "/documents/" + d + "/read", problems)));
        }
        List<Field> form = fields(root.path("form"), "/form", problems);
        if (!problems.isEmpty()) {
            return new Mapped(null, problems);
        }
        CaseType caseType = new CaseType(
                root.get("id").asString(),
                root.get("version").asInt(),
                root.get("title").asString(),
                text(root, "description"),
                documents,
                form,
                rules(root.path("rules")));
        return new Mapped(caseType, List.of());
    }

    private static Rules rules(JsonNode node) {
        List<Rules.Fixed> fixed = new ArrayList<>();
        node.path("fixed").forEach(rule -> {
            List<String> fields = new ArrayList<>();
            rule.path("fields").forEach(field -> fields.add(field.asString()));
            fixed.add(new Rules.Fixed(
                    rule.get("id").asString(),
                    rule.get("check").asString(),
                    fields,
                    rule.has("days") ? rule.get("days").asInt() : null,
                    decimal(rule, "max"),
                    ifFails(rule),
                    rule.get("reason").asString()));
        });
        List<Rules.Model> model = new ArrayList<>();
        node.path("model")
                .forEach(rule -> model.add(new Rules.Model(
                        rule.get("id").asString(),
                        rule.get("document").asString(),
                        rule.get("question").asString(),
                        ifFails(rule),
                        rule.get("reason").asString())));
        List<Rules.Escalation> escalate = new ArrayList<>();
        node.path("escalate")
                .forEach(rule -> escalate.add(escalation(rule.get("when").asString())));
        return new Rules(fixed, model, escalate);
    }

    private static Rules.IfFails ifFails(JsonNode rule) {
        return switch (rule.get("ifFails").asString()) {
            case "reject" -> Rules.IfFails.REJECT;
            case "admin" -> Rules.IfFails.ADMIN;
            default -> throw new IllegalStateException("the schema allows no ifFails " + rule.get("ifFails"));
        };
    }

    private static Rules.Escalation escalation(String when) {
        return switch (when) {
            case "any-unsure" -> Rules.Escalation.ANY_UNSURE;
            case "field-not-read" -> Rules.Escalation.FIELD_NOT_READ;
            default -> throw new IllegalStateException("the schema allows no escalation " + when);
        };
    }

    private static List<Field> fields(JsonNode nodes, String path, List<Problem> problems) {
        List<Field> fields = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            Field field = field(nodes.get(i), path + "/" + i, problems);
            if (field != null) {
                fields.add(field);
            }
        }
        return fields;
    }

    private static @Nullable Field field(JsonNode node, String path, List<Problem> problems) {
        String id = node.get("id").asString();
        String label = node.get("label").asString();
        String help = text(node, "help");
        boolean required = node.path("required").asBoolean(true);
        return switch (node.get("type").asString()) {
            case "text" ->
                new Field.Text(
                        id,
                        label,
                        help,
                        required,
                        node.has("minLength") ? node.get("minLength").asInt() : null,
                        node.path("maxLength").asInt(200),
                        text(node, "pattern"),
                        node.path("multiline").asBoolean(false));
            case "date" -> {
                DateLimit min = date(node, "min", path, problems);
                DateLimit max = date(node, "max", path, problems);
                yield new Field.Date(id, label, help, required, min, max);
            }
            case "number" ->
                new Field.Numeric(
                        id,
                        label,
                        help,
                        required,
                        decimal(node, "min"),
                        decimal(node, "max"),
                        node.path("integer").asBoolean(false),
                        text(node, "unit"));
            case "choice" -> {
                List<Field.Option> options = new ArrayList<>();
                node.path("options")
                        .forEach(option -> options.add(new Field.Option(
                                option.get("value").asString(),
                                option.get("label").asString())));
                yield new Field.Choice(id, label, help, required, options);
            }
            case "yes-no" -> new Field.YesNo(id, label, help, required);
            case "email" -> new Field.Email(id, label, help, required);
            default -> throw new IllegalStateException("the schema allows no field type " + node.get("type"));
        };
    }

    private static @Nullable DateLimit date(JsonNode node, String key, String path, List<Problem> problems) {
        String text = text(node, key);
        if (text == null) {
            return null;
        }
        try {
            return DateLimit.parse(text);
        } catch (DateTimeParseException e) {
            problems.add(new Problem(path + "/" + key, "not a real date: " + text));
            return null;
        }
    }

    private static @Nullable String text(JsonNode node, String key) {
        JsonNode value = node.get(key);
        return value == null || value.isNull() ? null : value.asString();
    }

    private static @Nullable BigDecimal decimal(JsonNode node, String key) {
        JsonNode value = node.get(key);
        return value == null || value.isNull() ? null : value.decimalValue();
    }
}
