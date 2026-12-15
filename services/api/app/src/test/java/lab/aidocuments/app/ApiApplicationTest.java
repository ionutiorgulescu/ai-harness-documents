package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Starts the whole application on a random port, against a real Postgres, and calls it over HTTP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(ApiApplicationTest.ThreadProbe.class)
class ApiApplicationTest {

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @Test
    void health_is_up_with_the_database() throws Exception {
        HttpResponse<String> response = ApiContract.check("GET", get("/actuator/health"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
        // Health includes the database (DOWN if Postgres can't be reached), but hides the details.
        assertThat(get("/actuator/health/db").statusCode()).isEqualTo(404);
    }

    @Test
    void liveness_and_readiness_probes_are_up() throws Exception {
        assertThat(get("/actuator/health/liveness").body()).contains("\"status\":\"UP\"");
        assertThat(get("/actuator/health/readiness").body()).contains("\"status\":\"UP\"");
    }

    @Test
    void every_other_actuator_endpoint_is_closed() throws Exception {
        // These would leak configuration, environment variables or a heap dump. They aren't
        // exposed, and the security rules refuse them before Actuator is even asked.
        for (String path :
                new String[] {"/actuator/env", "/actuator/configprops", "/actuator/heapdump", "/actuator/beans"}) {
            assertThat(get(path).statusCode()).as(path).isEqualTo(401);
        }
    }

    @Test
    void requests_run_on_virtual_threads() throws Exception {
        assertThat(get("/test/thread").body()).isEqualTo("virtual=true");
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /** Test-only endpoint that reports which kind of thread served the request. */
    @RestController
    static class ThreadProbe {

        /** Opens /test/** for this test only; everything else keeps the app's rules. */
        @Bean
        @Order(0)
        SecurityFilterChain openTestEndpoints(HttpSecurity http) {
            return http.securityMatcher("/test/**")
                    .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                    .build();
        }

        @GetMapping("/test/thread")
        String thread() {
            return "virtual=" + Thread.currentThread().isVirtual();
        }
    }
}
