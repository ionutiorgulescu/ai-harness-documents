package lab.aidocuments.app.readings;

import java.time.LocalDate;
import java.util.List;
import lab.aidocuments.core.casetypes.DateLimit;
import lab.aidocuments.core.casetypes.Field;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * A document's fields as the gateway's contract describes them ({@code FieldToRead} in
 * contracts/ai-gateway.openapi.yaml). "today" in a date limit becomes a plain date: the day the
 * application was sent, in the applicants' time zone, so reading it again later gives the same.
 */
final class GatewayFields {

    // The gateway's own ceiling on a text field's length.
    private static final int LONGEST_TEXT = 5000;

    private GatewayFields() {}

    static List<ObjectNode> of(List<Field> fields, LocalDate today, JsonMapper json) {
        return fields.stream().map(field -> of(field, today, json)).toList();
    }

    private static ObjectNode of(Field field, LocalDate today, JsonMapper json) {
        ObjectNode node = json.createObjectNode().put("id", field.id()).put("label", field.label());
        switch (field) {
            case Field.Text text -> {
                node.put("type", "text").put("maxLength", Math.min(text.maxLength(), LONGEST_TEXT));
                if (text.minLength() != null) {
                    node.put("minLength", text.minLength());
                }
                if (text.pattern() != null) {
                    node.put("pattern", text.pattern());
                }
            }
            case Field.Numeric number -> {
                node.put("type", "number").put("integer", number.integer());
                if (number.min() != null) {
                    node.put("min", number.min());
                }
                if (number.max() != null) {
                    node.put("max", number.max());
                }
                if (number.unit() != null) {
                    node.put("unit", number.unit());
                }
            }
            case Field.Date date -> {
                node.put("type", "date");
                if (date.min() != null) {
                    node.put("min", day(date.min(), today).toString());
                }
                if (date.max() != null) {
                    node.put("max", day(date.max(), today).toString());
                }
            }
            case Field.Choice choice -> {
                node.put("type", "choice");
                var options = node.putArray("options");
                choice.options()
                        .forEach(option ->
                                options.addObject().put("value", option.value()).put("label", option.label()));
            }
            case Field.YesNo ignored -> node.put("type", "yes-no");
            case Field.Email ignored -> node.put("type", "email");
        }
        return node;
    }

    private static LocalDate day(DateLimit limit, LocalDate today) {
        return switch (limit) {
            case DateLimit.Today ignored -> today;
            case DateLimit.On on -> on.date();
        };
    }
}
