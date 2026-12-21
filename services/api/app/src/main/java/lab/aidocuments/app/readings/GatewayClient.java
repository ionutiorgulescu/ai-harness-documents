package lab.aidocuments.app.readings;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The model gateway's {@code POST /read} and {@code POST /check} (contracts/ai-gateway.openapi.yaml),
 * like a NestJS service wrapping an {@code HttpService} call. One document per call: the file, and
 * one {@code fields} part per field or one {@code questions} part per question.
 */
@Component
public class GatewayClient {

    private final RestClient http;
    private final JsonMapper json;

    GatewayClient(ReadingProperties settings, JsonMapper json) {
        // HTTP/1.1 on purpose: the JDK's default asks every plain-http request to upgrade to HTTP/2
        // (h2c), which the gateway's uvicorn refuses with two warnings each time.
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build());
        factory.setReadTimeout(settings.gatewayTimeout());
        this.http = RestClient.builder()
                .baseUrl(settings.gatewayUrl().toString())
                .requestFactory(factory)
                .build();
        this.json = json;
    }

    /** The contract's {@code Reading}; {@code fields} is kept as JSON, to be encrypted as it is. */
    record Reading(String provider, String model, String modelVersion, int pages, int durationMs, JsonNode fields) {

        int fieldsRead() {
            int read = 0;
            for (JsonNode field : fields) {
                if ("read".equals(field.path("status").asString())) {
                    read++;
                }
            }
            return read;
        }

        int fieldsNotRead() {
            return fields.size() - fieldsRead();
        }
    }

    /** The contract's {@code Check}: one answer per question, in the order asked. */
    public record Check(
            String provider, String model, String modelVersion, int pages, int durationMs, List<Answer> answers) {
        public Check {
            answers = List.copyOf(answers);
        }
    }

    /**
     * One answer: {@code yes} or {@code no} with evidence and page, or {@code unsure} with a reason
     * and maybe a detail that never quotes the document.
     */
    public record Answer(
            String id,
            String answer,
            @Nullable String evidence,
            @Nullable Integer page,
            @Nullable String reason,
            @Nullable String detail) {}

    /** A question for {@code /check}: a model rule's id and its question. */
    public record Question(String id, String question) {}

    /** The gateway answered with an error: its status and the problem's title, never values. */
    public static final class GatewayException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        GatewayException(int status, String title) {
            super("The gateway answered " + status + " (" + title + ")");
        }
    }

    Reading read(byte[] file, List<ObjectNode> fields) {
        Reading reading = post("/read", file, "fields", fields, Reading.class);
        if (reading == null) {
            throw new IllegalStateException("The gateway answered without a reading");
        }
        return reading;
    }

    /** Asks the questions about the document; an answer the gateway couldn't use is unsure. */
    public Check check(byte[] file, List<Question> questions) {
        Check check = post("/check", file, "questions", questions, Check.class);
        if (check == null) {
            throw new IllegalStateException("The gateway answered without a check");
        }
        if (check.answers().size() != questions.size()) {
            throw new IllegalStateException(
                    "The gateway answered " + check.answers().size() + " of " + questions.size() + " questions");
        }
        return check;
    }

    private <T> @Nullable T post(String path, byte[] file, String partName, List<?> jsonParts, Class<T> type) {
        MultiValueMap<String, HttpEntity<?>> parts = new LinkedMultiValueMap<>();
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        // The gateway judges the file by its bytes; the name only marks the part as a file.
        parts.add("file", new HttpEntity<>(new NamedBytes(file), fileHeaders));
        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
        for (Object part : jsonParts) {
            parts.add(partName, new HttpEntity<>(json.writeValueAsBytes(part), jsonHeaders));
        }
        return http.post()
                .uri(path)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(parts)
                .retrieve()
                .onStatus(HttpStatusCode::isError, (request, response) -> {
                    String title =
                            json.readTree(response.getBody()).path("title").asString("no title");
                    throw new GatewayException(response.getStatusCode().value(), title);
                })
                .body(type);
    }

    private static final class NamedBytes extends ByteArrayResource {
        NamedBytes(byte[] bytes) {
            super(bytes);
        }

        @Override
        public String getFilename() {
            return "document";
        }
    }
}
