package lab.aidocuments.app.casetypes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import lab.aidocuments.core.casetypes.CaseType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.diagnostics.FailureAnalysis;

class CaseTypeLoaderTest {

    private static final String SCHEMA = "classpath:contracts/case-type.schema.json";

    @TempDir
    Path dir;

    private static String caseType(String id, int version) {
        return """
                id: %s
                version: %d
                title: Example
                documents:
                  - id: doc
                    title: A document
                    accept: [application/pdf]
                    maxSizeMb: 5
                form: []
                """.formatted(id, version);
    }

    private void write(String relative, String content) throws IOException {
        Path file = dir.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private CaseTypeProperties properties() {
        return new CaseTypeProperties(dir.toUri().toString(), SCHEMA);
    }

    @Test
    void the_packed_case_types_load() {
        var caseTypes = new CaseTypeLoader()
                .load(new CaseTypeProperties("classpath:case-types/", SCHEMA))
                .caseTypes();
        assertThat(caseTypes.latest("car-sale")).map(CaseType::version).contains(1);
    }

    @Test
    void every_version_of_every_case_type_loads() throws IOException {
        write("car-sale/1.yaml", caseType("car-sale", 1));
        write("car-sale/2.yaml", caseType("car-sale", 2));
        write("bike-sale/1.yaml", caseType("bike-sale", 1));

        var caseTypes = new CaseTypeLoader().load(properties()).caseTypes();

        assertThat(caseTypes.all())
                .extracting(c -> c.id() + "/" + c.version())
                .containsExactly("bike-sale/1", "car-sale/1", "car-sale/2");
    }

    @Test
    void a_file_must_be_where_its_id_and_version_say() throws IOException {
        write("car-sale/1.yaml", caseType("car-sale", 1));
        write("car-sale/2.yaml", caseType("car-sale", 3));

        assertThatThrownBy(() -> new CaseTypeLoader().load(properties()))
                .isInstanceOfSatisfying(
                        InvalidCaseTypes.class,
                        e -> assertThat(e.problems())
                                .extracting(FileProblem::toString)
                                .containsExactly(
                                        "case-types/car-sale/2.yaml:1  /  should be at case-types/car-sale/3.yaml, "
                                                + "where its id and version say"));
    }

    @Test
    void versions_run_from_1_without_gaps() throws IOException {
        write("car-sale/1.yaml", caseType("car-sale", 1));
        write("car-sale/3.yaml", caseType("car-sale", 3));

        assertThatThrownBy(() -> new CaseTypeLoader().load(properties()))
                .isInstanceOfSatisfying(
                        InvalidCaseTypes.class,
                        e -> assertThat(e.problems())
                                .extracting(FileProblem::message)
                                .containsExactly("versions must run from 1 without gaps, but are [1, 3]"));
    }

    @Test
    void every_problem_in_every_file_is_reported_at_once() throws IOException {
        write("car-sale/1.yaml", caseType("car-sale", 1).replace("maxSizeMb: 5", "maxSizeMb: 500"));
        write("bike-sale/1.yaml", caseType("bike-sale", 1).replace("form: []", "form: []\nadvice: []"));

        assertThatThrownBy(() -> new CaseTypeLoader().load(properties()))
                .isInstanceOfSatisfying(
                        InvalidCaseTypes.class,
                        e -> assertThat(e.problems())
                                .extracting(FileProblem::toString)
                                .containsExactly(
                                        "case-types/bike-sale/1.yaml:10  /  unknown key \"advice\" (misspelt, or not allowed here)",
                                        "case-types/car-sale/1.yaml:8  /documents/0/maxSizeMb  must be <= 25"));
    }

    @Test
    void spring_boot_reports_the_problems_instead_of_a_stack_trace() {
        var cause = new InvalidCaseTypes(java.util.List.of(new FileProblem("case-types/x/1.yaml", 3, "/id", "wrong")));
        FailureAnalysis analysis = new InvalidCaseTypesAnalyzer().analyze(new IllegalStateException(cause));
        assertThat(analysis.getDescription()).contains("case-types/x/1.yaml:3  /id  wrong");
        assertThat(analysis.getAction()).contains("pnpm case-types:check");
    }
}
