package lab.aidocuments.core.deciding;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lab.aidocuments.core.rules.Value;

/**
 * The values fixed rules look at, by the names rules use: {@code form.<field>},
 * {@code <document>.<field>} and {@code today}. A name with no value is a form field left empty
 * or a document field that wasn't read.
 */
public record Facts(Map<String, Value> values) {

    public static final String TODAY = "today";

    public Facts {
        values = Map.copyOf(values);
    }

    /** The form's values and the readings' values, by name, with today's date added. */
    public static Facts of(Map<String, Value> values, LocalDate today) {
        Map<String, Value> all = new HashMap<>(values);
        all.put(TODAY, new Value.Day(today));
        return new Facts(all);
    }

    public Optional<Value> value(String name) {
        return Optional.ofNullable(values.get(name));
    }
}
