package lab.aidocuments.app.casetypes;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.path.NodePath;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.CaseTypeChecks;
import lab.aidocuments.core.casetypes.Problem;
import org.jspecify.annotations.Nullable;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.api.lowlevel.Compose;
import org.snakeyaml.engine.v2.api.lowlevel.Parse;
import org.snakeyaml.engine.v2.events.AliasEvent;
import org.snakeyaml.engine.v2.events.CollectionStartEvent;
import org.snakeyaml.engine.v2.events.Event;
import org.snakeyaml.engine.v2.events.NodeEvent;
import org.snakeyaml.engine.v2.events.ScalarEvent;
import org.snakeyaml.engine.v2.exceptions.Mark;
import org.snakeyaml.engine.v2.exceptions.MarkedYamlEngineException;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;
import org.snakeyaml.engine.v2.nodes.MappingNode;
import org.snakeyaml.engine.v2.nodes.Node;
import org.snakeyaml.engine.v2.nodes.NodeTuple;
import org.snakeyaml.engine.v2.nodes.ScalarNode;
import org.snakeyaml.engine.v2.nodes.SequenceNode;
import org.snakeyaml.engine.v2.schema.CoreSchema;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads one case-type file the way ADR 0024 says, and the TypeScript check in contracts/ does:
 * strict YAML 1.2 and plain data only, then the JSON Schema, then core's checks. Problems come
 * with the line they are on.
 */
public final class CaseTypeReader {

    private static final String SCHEMA_ID = "urn:documents:case-type";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Schema schema;

    public CaseTypeReader(String schemaJson) {
        SchemaRegistry registry = SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12, b -> b.schemas(Map.of(SCHEMA_ID, schemaJson)));
        this.schema = registry.getSchema(SchemaLocation.of(SCHEMA_ID));
    }

    /** What reading a file gave: the case type, or every problem that stopped it. */
    public sealed interface Result {
        record Read(CaseType caseType) implements Result {}

        record Invalid(List<FileProblem> problems) implements Result {
            public Invalid {
                problems = List.copyOf(problems);
            }
        }
    }

    public Result read(String file, String source) {
        LoadSettings settings = LoadSettings.builder()
                .setLabel(file)
                .setSchema(new CoreSchema()) // YAML 1.2: only true and false are booleans
                .setAllowDuplicateKeys(false)
                .setUseMarks(true)
                .build();
        List<FileProblem> problems = new ArrayList<>();
        Object data;
        Node root;
        try {
            plainDataOnly(file, new Parse(settings).parseString(source), problems);
            if (!problems.isEmpty()) {
                return new Result.Invalid(problems);
            }
            data = new Load(settings).loadFromString(source);
            root = new Compose(settings).composeString(source).orElse(null);
        } catch (MarkedYamlEngineException e) {
            return new Result.Invalid(List.of(new FileProblem(file, line(e.getProblemMark()), "", yamlMessage(e))));
        } catch (YamlEngineException e) {
            return new Result.Invalid(List.of(new FileProblem(file, 1, "", String.valueOf(e.getMessage()))));
        }

        JsonNode json = JSON.valueToTree(data);
        List<Error> errors = schema.validate(json);
        if (!errors.isEmpty()) {
            for (Error error : errors) {
                if (isKnockOn(error, errors)) continue;
                String path = pointer(error.getInstanceLocation());
                String key = unknownKey(error);
                problems.add(
                        new FileProblem(file, lineOf(root, path, key), path.isEmpty() ? "/" : path, describe(error)));
            }
            return new Result.Invalid(problems);
        }

        CaseTypeMapper.Mapped mapped = CaseTypeMapper.map(json);
        List<Problem> found = new ArrayList<>(mapped.problems());
        if (mapped.caseType() != null) {
            found.addAll(CaseTypeChecks.of(mapped.caseType()));
        }
        if (found.isEmpty() && mapped.caseType() != null) {
            return new Result.Read(mapped.caseType());
        }
        for (Problem problem : found) {
            problems.add(new FileProblem(file, lineOf(root, problem.path(), null), problem.path(), problem.message()));
        }
        return new Result.Invalid(problems);
    }

    // A case type is plain data: no anchors, aliases or explicit tags. The parser accepts them, so
    // they are refused here, from the events, before anything is built from them.
    private static void plainDataOnly(String file, Iterable<Event> events, List<FileProblem> problems) {
        for (Event event : events) {
            int line = line(event.getStartMark());
            if (event instanceof AliasEvent alias) {
                problems.add(new FileProblem(file, line, "", "alias *" + anchor(alias) + " not allowed"));
                continue;
            }
            if (event instanceof NodeEvent node && node.getAnchor().isPresent()) {
                problems.add(new FileProblem(file, line, "", "anchor &" + anchor(node) + " not allowed"));
            }
            Optional<String> tag = switch (event) {
                case ScalarEvent scalar -> scalar.getTag();
                case CollectionStartEvent collection -> collection.getTag();
                default -> Optional.empty();
            };
            tag.ifPresent(t -> problems.add(new FileProblem(file, line, "", "tag " + t + " not allowed")));
        }
    }

    private static String anchor(NodeEvent event) {
        return event.getAnchor().map(Object::toString).orElse("");
    }

    private static String yamlMessage(MarkedYamlEngineException e) {
        String problem = e.getProblem();
        return problem.startsWith("found duplicate key") ? "Map keys must be unique" : problem;
    }

    private static int line(Optional<Mark> mark) {
        return mark.map(m -> m.getLine() + 1).orElse(1);
    }

    // Errors that only repeat another one, as in the TypeScript check: a key whose own value
    // failed is also reported as unknown, because a failed branch evaluates nothing.
    private static boolean isKnockOn(Error error, List<Error> all) {
        String key = unknownKey(error);
        if (key == null) {
            return false;
        }
        String at = pointer(error.getInstanceLocation()) + "/" + key;
        return all.stream()
                .anyMatch(other -> pointer(other.getInstanceLocation()).startsWith(at));
    }

    private static @Nullable String unknownKey(Error error) {
        String keyword = error.getKeyword();
        if (!"unevaluatedProperties".equals(keyword) && !"additionalProperties".equals(keyword)) {
            return null;
        }
        return error.getProperty();
    }

    // The same wording as Ajv's in the TypeScript check, so both sides report a file alike.
    private static String describe(Error error) {
        Object[] args = error.getArguments() == null ? new Object[0] : error.getArguments();
        String first = args.length > 0 ? String.valueOf(args[0]) : "";
        String path = pointer(error.getInstanceLocation());
        return switch (error.getKeyword()) {
            case "unevaluatedProperties", "additionalProperties" ->
                "unknown key \"" + unknownKey(error)
                        + "\" (misspelt, or not allowed "
                        + (path.matches(".*/(form|read)/\\d+$") ? "for this field's type" : "here") + ")";
            case "required" -> "missing \"" + error.getProperty() + "\"";
            case "enum" -> "must be one of: " + enumValues(error);
            case "pattern" -> "must match pattern \"" + first + "\"";
            case "minimum" -> "must be >= " + first;
            case "maximum" -> "must be <= " + first;
            case "minItems" -> "must NOT have fewer than " + first + " items";
            default -> error.getMessage();
        };
    }

    private static String enumValues(Error error) {
        JsonNode values = error.getSchemaNode();
        if (values == null || !values.isArray()) {
            return String.valueOf(error.getMessage());
        }
        List<String> names = new ArrayList<>();
        values.forEach(value -> names.add(value.asString()));
        return String.join(", ", names);
    }

    private static String pointer(NodePath path) {
        StringBuilder pointer = new StringBuilder();
        for (int i = 0; i < path.getNameCount(); i++) {
            pointer.append('/')
                    .append(String.valueOf(path.getElement(i))
                            .replace("~", "~0")
                            .replace("/", "~1"));
        }
        return pointer.toString();
    }

    /** The line of what {@code pointer} names; for an unknown {@code key}, the line of that key. */
    static int lineOf(@Nullable Node root, String pointer, @Nullable String key) {
        Node node = root;
        for (String part : Arrays.stream(pointer.split("/")).skip(1).collect(Collectors.toList())) {
            String name = part.replace("~1", "/").replace("~0", "~");
            node = switch (node) {
                case MappingNode map -> valueOf(map, name);
                case SequenceNode list
                when name.matches("\\d+")
                        && Integer.parseInt(name) < list.getValue().size() ->
                    list.getValue().get(Integer.parseInt(name));
                case null, default -> null;
            };
        }
        if (key != null && node instanceof MappingNode map) {
            for (NodeTuple tuple : map.getValue()) {
                if (tuple.getKeyNode() instanceof ScalarNode scalar
                        && scalar.getValue().equals(key)) {
                    return line(scalar.getStartMark());
                }
            }
        }
        return node == null ? 1 : line(node.getStartMark());
    }

    private static @Nullable Node valueOf(MappingNode map, String key) {
        for (NodeTuple tuple : map.getValue()) {
            if (tuple.getKeyNode() instanceof ScalarNode scalar
                    && scalar.getValue().equals(key)) {
                return tuple.getValueNode();
            }
        }
        return null;
    }
}
