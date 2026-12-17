package lab.aidocuments.app.applications;

import java.util.LinkedHashMap;
import java.util.Map;
import lab.aidocuments.app.outbox.Jsonb;
import lab.aidocuments.core.applications.FieldValue;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Form values between JSON and core's {@link FieldValue}: what the request holds, what the
 * {@code form_values} column stores, and what the API answers (the contract's FieldValues).
 */
final class FormValues {

    private FormValues() {}

    /** The request's values: strings, numbers and booleans; anything else becomes {@code Other}. */
    static Map<String, FieldValue> read(JsonNode values) {
        Map<String, FieldValue> read = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : values.properties()) {
            JsonNode value = entry.getValue();
            FieldValue field;
            if (value.isString()) {
                field = new FieldValue.Text(value.asString());
            } else if (value.isNumber()) {
                field = new FieldValue.Amount(value.decimalValue());
            } else if (value.isBoolean()) {
                field = new FieldValue.YesNo(value.booleanValue());
            } else {
                field = new FieldValue.Other();
            }
            read.put(entry.getKey(), field);
        }
        return read;
    }

    /** For the {@code form_values} column. Only checked values arrive here, so never {@code Other}. */
    static Jsonb write(JsonMapper json, Map<String, FieldValue> values) {
        ObjectNode object = json.createObjectNode();
        values.forEach((id, value) -> {
            switch (value) {
                case FieldValue.Text text -> object.put(id, text.text());
                case FieldValue.Amount amount -> object.put(id, amount.amount());
                case FieldValue.YesNo yesNo -> object.put(id, yesNo.yes());
                case FieldValue.Other _ -> throw new IllegalArgumentException("unchecked value for " + id);
            }
        });
        return new Jsonb(json.writeValueAsString(object));
    }

    /** The stored values, as the API answers them. */
    static Map<String, Object> answer(JsonMapper json, Jsonb stored) {
        Map<String, Object> answer = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : json.readTree(stored.json()).properties()) {
            JsonNode value = entry.getValue();
            Object plain = value.isNumber()
                    ? (Object) value.decimalValue()
                    : value.isBoolean() ? value.booleanValue() : value.asString();
            answer.put(entry.getKey(), plain);
        }
        return answer;
    }
}
