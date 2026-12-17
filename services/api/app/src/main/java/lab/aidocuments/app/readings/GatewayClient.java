package lab.aidocuments.app.readings;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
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
 * The model gateway's {@code POST /read} (contracts/ai-gateway.openapi.yaml), like a NestJS service
 * wrapping an {@code HttpService} call. One document per call: the file, and one {@code fields}
 * part per field.
 */
@Component
class GatewayClient {

    private final RestClient http;
    private final JsonMapper json;

    GatewayClient(ReadingProperties settings, JsonMapper json) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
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

    /** The gateway answered with an error: its status and the problem's title, never values. */
    static final class GatewayException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        GatewayException(int status, String title) {
            super("The gateway answered " + status + " (" + title + ")");
        }
    }

    Reading read(byte[] file, List<ObjectNode> fields) {
        MultiValueMap<String, HttpEntity<?>> parts = new LinkedMultiValueMap<>();
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        // The gateway judges the file by its bytes; the name only marks the part as a file.
        parts.add("file", new HttpEntity<>(new NamedBytes(file), fileHeaders));
        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
        for (ObjectNode field : fields) {
            parts.add("fields", new HttpEntity<>(json.writeValueAsBytes(field), jsonHeaders));
        }
        Reading reading = http.post()
                .uri("/read")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(parts)
                .retrieve()
                .onStatus(HttpStatusCode::isError, (request, response) -> {
                    String title =
                            json.readTree(response.getBody()).path("title").asString("no title");
                    throw new GatewayException(response.getStatusCode().value(), title);
                })
                .body(Reading.class);
        if (reading == null) {
            throw new IllegalStateException("The gateway answered without a reading");
        }
        return reading;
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
