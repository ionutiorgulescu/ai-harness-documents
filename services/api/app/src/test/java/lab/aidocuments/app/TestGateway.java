package lab.aidocuments.app;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.test.context.DynamicPropertyRegistry;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * A model gateway for the tests, started once and shared, like {@link TestLocalStack}: it answers
 * {@code POST /read} as the real one does with its fake provider, and checks every request and
 * answer against contracts/ai-gateway.openapi.yaml, so the API and the gateway can't drift apart.
 * Like a {@code nock} scope in a Node test, but a real HTTP server.
 */
public final class TestGateway {

    private static final String ID = "urn:documents:ai-gateway:v1";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final SchemaRegistry SCHEMAS = schemas();
    private static final Pattern BOUNDARY = Pattern.compile("boundary=\"?([^\";]+)\"?");
    private static final Pattern NAME = Pattern.compile("name=\"([^\"]+)\"");

    /** One request the gateway got: the file's bytes and the fields asked for. */
    public static final class Request {

        private final byte[] file;
        private final List<JsonNode> fields;

        Request(byte[] file, List<JsonNode> fields) {
            this.file = file.clone();
            this.fields = List.copyOf(fields);
        }

        public byte[] file() {
            return file.clone();
        }

        public List<JsonNode> fields() {
            return fields;
        }

        public JsonNode field(String id) {
            return fields.stream()
                    .filter(field -> field.path("id").asString().equals(id))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No field " + id + " was asked for"));
        }
    }

    private static final List<Request> REQUESTS = new CopyOnWriteArrayList<>();
    private static volatile Map<String, Object> values = Map.of();
    private static volatile int failingWith = 0;

    @SuppressWarnings("resource") // runs until the tests end
    private static final HttpServer SERVER = started();

    private TestGateway() {}

    private static HttpServer started() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/read", TestGateway::read);
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** For {@code @DynamicPropertySource}: the worker sends documents here. */
    static void register(DynamicPropertyRegistry registry) {
        InetSocketAddress address = SERVER.getAddress();
        String host = address.getAddress() instanceof Inet6Address
                ? "[" + address.getAddress().getHostAddress() + "]"
                : address.getAddress().getHostAddress();
        registry.add("documents.reading.gateway-url", () -> "http://" + host + ":" + address.getPort());
    }

    /** From now on, fields with these ids are read with these values; the others aren't found. */
    public static void reads(Map<String, Object> fieldValues) {
        values = Map.copyOf(fieldValues);
        failingWith = 0;
    }

    /** From now on, every request is answered with this status, as a provider that is away. */
    public static void fails(int status) {
        failingWith = status;
    }

    public static List<Request> requests() {
        return List.copyOf(REQUESTS);
    }

    public static void reset() {
        REQUESTS.clear();
        values = Map.of();
        failingWith = 0;
    }

    private static void read(HttpExchange exchange) throws IOException {
        try (exchange) {
            String contentType =
                    Objects.requireNonNullElse(exchange.getRequestHeaders().getFirst("Content-Type"), "");
            byte[] body = exchange.getRequestBody().readAllBytes();
            Request request = parse(contentType, body);
            REQUESTS.add(request);
            if (failingWith != 0) {
                respond(exchange, failingWith, "application/problem+json", problem(failingWith));
                return;
            }
            String reading = reading(request.fields());
            check("#/components/schemas/Reading", reading);
            respond(exchange, 200, "application/json", reading);
        } catch (AssertionError e) {
            // The test that sent the request sees the worker fail; the reason is in the output.
            System.err.println("TestGateway: " + e.getMessage());
            respond(exchange, 500, "application/problem+json", problem(500));
        }
    }

    /** Splits the multipart body and checks each part as the contract describes it. */
    private static Request parse(String contentType, byte[] body) {
        if (!contentType.startsWith("multipart/form-data")) {
            throw new AssertionError("Not multipart/form-data: " + contentType);
        }
        Matcher boundary = BOUNDARY.matcher(contentType);
        if (!boundary.find()) {
            throw new AssertionError("No boundary in " + contentType);
        }
        // ISO-8859-1 keeps every byte as one character, so the file's bytes come back unchanged.
        String text = new String(body, StandardCharsets.ISO_8859_1);
        byte[] file = null;
        List<JsonNode> fields = new ArrayList<>();
        for (String part : Pattern.compile("--" + Pattern.quote(boundary.group(1)))
                .splitAsStream(text)
                .toList()) {
            int headersEnd = part.indexOf("\r\n\r\n");
            if (headersEnd < 0) {
                continue; // the preamble, or the closing "--"
            }
            String headers = part.substring(0, headersEnd);
            String content = part.substring(headersEnd + 4, part.length() - 2); // without the closing CRLF
            Matcher name = NAME.matcher(headers);
            if (!name.find()) {
                throw new AssertionError("A part without a name: " + headers);
            }
            switch (name.group(1)) {
                case "file" -> {
                    if (!headers.contains("filename=")) {
                        throw new AssertionError("The file part has no filename, so it isn't sent as a file");
                    }
                    file = content.getBytes(StandardCharsets.ISO_8859_1);
                }
                case "fields" -> {
                    String field = new String(content.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
                    check("#/components/schemas/FieldToRead", field);
                    fields.add(JSON.readTree(field));
                }
                default -> throw new AssertionError("A part the contract doesn't have: " + name.group(1));
            }
        }
        if (file == null || fields.isEmpty()) {
            throw new AssertionError("A request needs a file and at least one field");
        }
        return new Request(file, fields);
    }

    private static String reading(List<JsonNode> fields) {
        ObjectNode reading = JSON.createObjectNode()
                .put("provider", "fake")
                .put("model", "fake")
                .put("modelVersion", "fake")
                .put("pages", 1)
                .put("durationMs", 5);
        ArrayNode results = reading.putArray("fields");
        Map<String, Object> known = values;
        for (JsonNode field : fields) {
            String id = field.path("id").asString();
            ObjectNode result = results.addObject().put("id", id);
            Object value = known.get(id);
            if (value == null) {
                result.put("status", "not-read").put("reason", "not-found");
            } else {
                result.put("status", "read")
                        .putPOJO("value", value)
                        .put("evidence", field.path("label").asString() + ": " + value)
                        .put("page", 1);
            }
        }
        return JSON.writeValueAsString(reading);
    }

    private static String problem(int status) {
        return JSON.writeValueAsString(
                JSON.createObjectNode().put("title", "Provider unavailable").put("status", status));
    }

    private static void check(String ref, String json) {
        List<Error> errors = SCHEMAS.getSchema(SchemaLocation.of(ID + ref)).validate(json, InputFormat.JSON);
        if (!errors.isEmpty()) {
            throw new AssertionError(ref + " doesn't match:\n  "
                    + String.join("\n  ", errors.stream().map(Error::toString).toList()) + "\n" + json);
        }
    }

    private static void respond(HttpExchange exchange, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static SchemaRegistry schemas() {
        try (InputStream in = Objects.requireNonNull(
                TestGateway.class.getResourceAsStream("/contracts/ai-gateway.openapi.yaml"),
                "contracts/ai-gateway.openapi.yaml is not on the test classpath")) {
            String json = JSON.writeValueAsString(YAMLMapper.builder().build().readTree(in));
            return SchemaRegistry.withDefaultDialect(
                    SpecificationVersion.DRAFT_2020_12, b -> b.schemas(Map.of(ID, json)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
