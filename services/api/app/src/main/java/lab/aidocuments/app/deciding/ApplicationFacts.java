package lab.aidocuments.app.deciding;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.DocumentType;
import lab.aidocuments.core.casetypes.Field;
import lab.aidocuments.core.rules.Value;
import tools.jackson.databind.JsonNode;

/**
 * The values the rules look at, by the names they use: {@code form.<field>} from the form, and
 * {@code <document>.<field>} for each field a reading has as read. A field not read, or a value
 * not of its field's kind, is left out, so the rules that need it don't run.
 */
final class ApplicationFacts {

    private ApplicationFacts() {}

    /**
     * @param form the form's values by field id (the {@code form_values} column)
     * @param readings each document's results, as the gateway gave them, by document id
     */
    static Map<String, Value> of(CaseType caseType, JsonNode form, Map<String, JsonNode> readings) {
        Map<String, Value> values = new HashMap<>();
        for (Field field : caseType.form()) {
            value(field, form.path(field.id())).ifPresent(value -> values.put("form." + field.id(), value));
        }
        for (DocumentType document : caseType.documents()) {
            JsonNode results = readings.get(document.id());
            if (results == null) {
                continue;
            }
            for (JsonNode result : results) {
                if (!"read".equals(result.path("status").asString())) {
                    continue;
                }
                String id = result.path("id").asString();
                document.read().stream()
                        .filter(field -> field.id().equals(id))
                        .findFirst()
                        .flatMap(field -> value(field, result.path("value")))
                        .ifPresent(value -> values.put(document.id() + "." + id, value));
            }
        }
        return values;
    }

    private static Optional<Value> value(Field field, JsonNode node) {
        return switch (field) {
            case Field.Text ignored -> text(node);
            case Field.Email ignored -> text(node);
            case Field.Choice ignored -> text(node);
            case Field.Numeric ignored ->
                node.isNumber() ? Optional.of(new Value.Amount(node.decimalValue())) : Optional.empty();
            case Field.Date ignored -> day(node);
            case Field.YesNo ignored -> Optional.empty(); // no check compares yes-or-no values
        };
    }

    private static Optional<Value> text(JsonNode node) {
        return node.isString() && !node.asString().isBlank()
                ? Optional.of(new Value.Text(node.asString()))
                : Optional.empty();
    }

    private static Optional<Value> day(JsonNode node) {
        if (!node.isString()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Value.Day(LocalDate.parse(node.asString())));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
