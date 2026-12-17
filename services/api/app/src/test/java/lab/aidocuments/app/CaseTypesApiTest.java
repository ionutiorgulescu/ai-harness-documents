package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@code GET /case-types} and {@code GET /case-types/{id}}, against the contract (step 3.6). */
class CaseTypesApiTest extends ApiTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void signed_out_nobody_reads_them() {
        Browser browser = new Browser();
        assertThat(get(browser, "/case-types").statusCode()).isEqualTo(401);
        assertThat(get(browser, "/case-types/car-sale").statusCode()).isEqualTo(401);
    }

    @Test
    void an_applicant_lists_the_forms_at_their_latest_version() {
        HttpResponse<String> response = get(signedIn("applicants"), "/case-types");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode list = JSON.readTree(response.body());
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("id").asString()).isEqualTo("car-sale");
        assertThat(list.get(0).get("version").asInt()).isEqualTo(2);
        assertThat(list.get(0).get("title").asString()).isEqualTo("Sell a car");
    }

    @Test
    void an_admin_reads_them_too() {
        assertThat(get(signedIn("admins"), "/case-types/car-sale").statusCode()).isEqualTo(200);
    }

    @Test
    void one_form_comes_in_full_with_the_files_defaults_filled_in() {
        HttpResponse<String> response = get(signedIn("applicants"), "/case-types/car-sale");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode vin = JSON.readTree(response.body()).get("form").get(0);
        assertThat(vin.get("id").asString()).isEqualTo("vin");
        assertThat(vin.get("type").asString()).isEqualTo("text");
        assertThat(vin.get("pattern").asString()).isEqualTo("^[A-HJ-NPR-Z0-9]{17}$");
        // Not in the file: the schema's defaults.
        assertThat(vin.get("required").asBoolean()).isTrue();
        assertThat(vin.get("maxLength").asInt()).isEqualTo(200);
        assertThat(vin.get("multiline").asBoolean()).isFalse();
        assertThat(vin.has("minLength"))
                .as("an absent limit is left out, not null")
                .isFalse();
    }

    @Test
    void the_full_form_is_itself_a_valid_case_type_file() throws IOException {
        HttpResponse<String> response = get(signedIn("applicants"), "/case-types/car-sale");

        String schema = new ClassPathResource("contracts/case-type.schema.json")
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        Schema fileSchema = SchemaRegistry.withDefaultDialect(
                        SpecificationVersion.DRAFT_2020_12, b -> b.schemas(Map.of("urn:case-type", schema)))
                .getSchema(SchemaLocation.of("urn:case-type"));
        assertThat(fileSchema.validate(response.body(), InputFormat.JSON)).isEmpty();
    }

    @Test
    void an_unknown_id_is_a_404_problem() {
        HttpResponse<String> response = get(signedIn("applicants"), "/case-types/boat-sale");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(type -> assertThat(type).startsWith("application/problem+json"));
        assertThat(response.body()).contains("No case type has the id \\\"boat-sale\\\".");
    }
}
