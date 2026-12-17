package lab.aidocuments.app.casetypes;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lab.aidocuments.core.casetypes.Field;
import lab.aidocuments.core.casetypes.Rules;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class CaseTypeReaderTest {

    private static final CaseTypeReader READER = new CaseTypeReader(resource("/contracts/case-type.schema.json"));

    static Stream<String> valid() {
        return examples("valid");
    }

    static Stream<String> invalid() {
        return examples("invalid");
    }

    @ParameterizedTest
    @MethodSource("valid")
    void a_valid_example_reads(String file) {
        assertThat(READER.read(file, example("valid", file))).isInstanceOf(CaseTypeReader.Result.Read.class);
    }

    // The same files and the same expected errors as the TypeScript check (contracts/case-types).
    @ParameterizedTest
    @MethodSource("invalid")
    void an_invalid_example_fails_for_its_stated_reason(String file) {
        String source = example("invalid", file);
        Matcher expected = Pattern.compile("(?m)^# error: (.+)$").matcher(source);
        assertThat(expected.find()).as("the file names its expected error").isTrue();

        List<String> problems = problems(READER.read(file, source)).stream()
                .map(p -> (p.path().isEmpty() ? "" : p.path()) + " " + p.message())
                .toList();

        assertThat(problems).anySatisfy(p -> assertThat(p).contains(expected.group(1)));
    }

    @Test
    void the_published_car_sale_reads() {
        var result = READER.read("car-sale/1.yaml", resource("/case-types/car-sale/1.yaml"));
        assertThat(result).isInstanceOf(CaseTypeReader.Result.Read.class);
        var caseType = ((CaseTypeReader.Result.Read) result).caseType();
        assertThat(caseType.id()).isEqualTo("car-sale");
        assertThat(caseType.documents()).extracting("id").containsExactly("id-card", "sale-contract");
        assertThat(caseType.form()).first().isInstanceOfSatisfying(Field.Text.class, vin -> {
            assertThat(vin.maxLength()).as("the schema's default").isEqualTo(200);
            assertThat(vin.required())
                    .as("fields are required unless they say otherwise")
                    .isTrue();
        });
        assertThat(caseType.rules()).as("version 1 has no rules").isEqualTo(Rules.NONE);
    }

    @Test
    void version_2_of_the_car_sale_reads_with_its_rules() {
        var result = READER.read("car-sale/2.yaml", resource("/case-types/car-sale/2.yaml"));
        assertThat(result).isInstanceOf(CaseTypeReader.Result.Read.class);
        var caseType = ((CaseTypeReader.Result.Read) result).caseType();
        assertThat(caseType.documents())
                .extracting("id")
                .containsExactly("id-card", "sale-contract", "tax-certificate");
        Rules rules = caseType.rules();
        assertThat(rules.fixed()).hasSize(12);
        assertThat(rules.fixed())
                .filteredOn(rule -> rule.ifFails() == Rules.IfFails.ADMIN)
                .extracting(Rules.Fixed::id)
                .containsExactly("certificate-recent", "filed-in-time");
        assertThat(rules.fixed())
                .filteredOn(rule -> rule.id().equals("no-local-debt"))
                .singleElement()
                .satisfies(rule -> assertThat(rule.max()).isEqualByComparingTo("0"));
        assertThat(rules.model())
                .extracting(Rules.Model::document)
                .containsExactly("sale-contract", "sale-contract", "id-card", "tax-certificate");
        assertThat(rules.escalate()).containsExactly(Rules.Escalation.ANY_UNSURE, Rules.Escalation.FIELD_NOT_READ);
    }

    @Test
    void yaml_1_2_keeps_no_and_on_as_text() {
        var read = (CaseTypeReader.Result.Read) READER.read("x", example("valid", "every-field-type.yaml"));
        var answer = (Field.Choice) read.caseType().form().stream()
                .filter(f -> f.id().equals("answer"))
                .findFirst()
                .orElseThrow();
        assertThat(answer.options()).extracting(Field.Option::value).containsExactly("no", "on");
    }

    @Test
    void a_problem_gives_the_line_of_the_key_at_fault() {
        String source = example("invalid", "misspelt-limit.yaml");
        int line = lineOf(source, "maxLenght:");
        assertThat(problems(READER.read("f", source))).singleElement().satisfies(p -> {
            assertThat(p.line()).isEqualTo(line);
            assertThat(p.path()).isEqualTo("/form/0");
        });
    }

    @Test
    void a_problem_is_reported_once_not_again_as_the_errors_it_causes() {
        // Java's own regex check, after the schema: the schema doesn't assert formats here.
        assertThat(problems(READER.read("f", example("invalid", "broken-pattern.yaml"))))
                .singleElement()
                .satisfies(p -> assertThat(p.path()).isEqualTo("/form/0/pattern"));
    }

    @Test
    void a_bad_limit_isnt_also_reported_as_an_unknown_key() {
        // A failed field-type branch evaluates nothing, so the validator also calls maxLength unknown.
        String source = example("valid", "minimal.yaml")
                .replace("form: []", "form:\n  - id: name\n    label: Name\n    type: text\n    maxLength: 0");
        assertThat(problems(READER.read("f", source)))
                .extracting(p -> p.path() + " " + p.message())
                .containsExactly("/form/0/maxLength must be >= 1");
    }

    @Test
    void checks_the_schema_cant_express_run_after_it_with_lines() {
        String source = """
                id: twice
                version: 1
                title: Twice
                documents:
                  - id: doc
                    title: A document
                    accept: [application/pdf]
                    maxSizeMb: 5
                form:
                  - id: name
                    label: Name
                    type: text
                  - id: name
                    label: Name again
                    type: text
                    minLength: 50
                    maxLength: 10
                  - id: when
                    label: When
                    type: date
                    min: '2026-02-30'
                """;
        assertThat(problems(READER.read("f", source)))
                .extracting(p -> p.line() + " " + p.path() + " " + p.message())
                .containsExactly("21 /form/2/min not a real date: 2026-02-30");
        String fixedDate = source.replace("'2026-02-30'", "'2026-02-28'");
        assertThat(problems(READER.read("f", fixedDate)))
                .extracting(p -> p.line() + " " + p.path() + " " + p.message())
                .containsExactly(
                        "13 /form/1 another field already has the id \"name\"",
                        "16 /form/1/minLength is more than maxLength (10)");
    }

    private static List<FileProblem> problems(CaseTypeReader.Result result) {
        assertThat(result).isInstanceOf(CaseTypeReader.Result.Invalid.class);
        return ((CaseTypeReader.Result.Invalid) result).problems();
    }

    private static int lineOf(String source, String text) {
        List<String> lines = source.lines().toList();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).contains(text)) return i + 1;
        }
        throw new AssertionError(text + " not found");
    }

    private static Stream<String> examples(String kind) {
        try {
            Resource[] files = new PathMatchingResourcePatternResolver()
                    .getResources("classpath:examples/case-types/" + kind + "/*.yaml");
            return Arrays.stream(files)
                    .map(Resource::getFilename)
                    .map(Objects::requireNonNull)
                    .sorted();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String example(String kind, String file) {
        return resource("/examples/case-types/" + kind + "/" + file);
    }

    private static String resource(String path) {
        try (InputStream in = Objects.requireNonNull(CaseTypeReaderTest.class.getResourceAsStream(path), path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
