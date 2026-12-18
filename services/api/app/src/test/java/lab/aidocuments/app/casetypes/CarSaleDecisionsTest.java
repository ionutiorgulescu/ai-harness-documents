package lab.aidocuments.app.casetypes;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.Rules.Escalation;
import lab.aidocuments.core.deciding.Decider;
import lab.aidocuments.core.deciding.Decision;
import lab.aidocuments.core.deciding.Facts;
import lab.aidocuments.core.deciding.ModelAnswer;
import lab.aidocuments.core.deciding.Outcome;
import lab.aidocuments.core.deciding.Result;
import lab.aidocuments.core.deciding.RuleResult;
import lab.aidocuments.core.rules.Value;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The published car sale's rules (case-types/car-sale/2.yaml) on the synthetic cases' values
 * (services/ai/src/synthetic_documents/cases.py), each reaching the outcome its case expects.
 * Every value here is synthetic.
 */
class CarSaleDecisionsTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-17");
    private static final CaseType CAR_SALE = carSale();

    private static final Map<String, ModelAnswer> ALL_YES = Map.of(
            "contract-complete", yes(),
            "signed-by-both", yes(),
            "id-card-front", yes(),
            "certificate-from-tax-office", yes());

    // The `good` case, seed 1.
    private static Map<String, Value> good() {
        Map<String, Value> values = new HashMap<>();
        values.put("form.vin", text("LKMZLTZJYV0E6SMAN"));
        values.put("form.plate", text("B 411 CZF"));
        values.put("form.sold-on", day("2026-11-30"));
        values.put("form.price", number("36300"));
        values.put("id-card.full-name", text("Andreea Ionescu"));
        values.put("id-card.cnp", text("2770203404189"));
        values.put("id-card.series", text("RD"));
        values.put("id-card.number", text("254450"));
        values.put("id-card.valid-until", day("2030-12-17"));
        values.put("sale-contract.seller-name", text("Andreea Ionescu"));
        values.put("sale-contract.seller-cnp", text("2770203404189"));
        values.put("sale-contract.buyer-name", text("Ana Cristina Șerban"));
        values.put("sale-contract.vin", text("LKMZLTZJYV0E6SMAN"));
        values.put("sale-contract.price", number("36300"));
        values.put("sale-contract.signed-on", day("2026-11-30"));
        values.put("tax-certificate.holder-name", text("Andreea Ionescu"));
        values.put("tax-certificate.holder-cnp", text("2770203404189"));
        values.put("tax-certificate.issued-on", day("2026-11-15"));
        values.put("tax-certificate.local-debt", number("0"));
        return values;
    }

    static Stream<Arguments> cases() {
        return Stream.of(
                scenario("good", Outcome.ACCEPTED, v -> {}),
                scenario("price-differs", Outcome.REJECTED, v -> v.put("sale-contract.price", number("38300"))),
                scenario("id-expired", Outcome.REJECTED, v -> v.put("id-card.valid-until", day("2026-10-02"))),
                scenario("local-debt", Outcome.REJECTED, v -> v.put("tax-certificate.local-debt", number("389.37"))),
                scenario("certificate-other-person", Outcome.REJECTED, v -> {
                    v.put("tax-certificate.holder-name", text("Mihai Popa"));
                    v.put("tax-certificate.holder-cnp", text("1900101400012"));
                }),
                scenario(
                        "old-certificate",
                        Outcome.WITH_ADMIN,
                        v -> v.put("tax-certificate.issued-on", day("2026-09-20"))),
                scenario("late-filing", Outcome.WITH_ADMIN, v -> {
                    v.put("form.sold-on", day("2026-10-20"));
                    v.put("sale-contract.signed-on", day("2026-10-20"));
                    v.put("tax-certificate.issued-on", day("2026-10-15"));
                }),
                scenario(
                        "names-reordered",
                        Outcome.WITH_ADMIN,
                        v -> v.put("sale-contract.seller-name", text("IONESCU Andreea"))),
                scenario("no-diacritics", Outcome.ACCEPTED, v -> {
                    v.put("id-card.full-name", text("Mădălina Țurcanu"));
                    v.put("sale-contract.seller-name", text("Madalina Turcanu"));
                    v.put("tax-certificate.holder-name", text("Mădălina Țurcanu"));
                }),
                // Read anyway, it is accepted; with its code unread, it goes to an admin.
                scenario("blurry-id", Outcome.ACCEPTED, v -> {}),
                scenario("blurry-id", Outcome.WITH_ADMIN, v -> v.remove("id-card.cnp")));
    }

    @ParameterizedTest(name = "{0} → {1}")
    @MethodSource("cases")
    void each_case_reaches_its_expected_outcome(String name, Outcome expected, Consumer<Map<String, Value>> change) {
        Map<String, Value> values = good();
        change.accept(values);

        Decision decision = Decider.decide(CAR_SALE, Facts.of(values, TODAY), ALL_YES);

        assertThat(decision.outcome()).as(name).isEqualTo(expected);
        assertThat(decision.results()).hasSize(16);
    }

    @Test
    void a_rejection_names_only_the_failed_rules_reasons() {
        Map<String, Value> values = good();
        values.put("sale-contract.price", number("38300"));
        values.put("tax-certificate.local-debt", number("389.37"));

        Decision decision = Decider.decide(CAR_SALE, Facts.of(values, TODAY), ALL_YES);

        assertThat(decision.reasons())
                .containsExactly(
                        "The price you typed is not the one in the contract.",
                        "The tax certificate shows local taxes still owed; a car can't be sold until they are paid.");
    }

    @Test
    void an_unread_code_leaves_every_rule_that_needs_it_not_run() {
        Map<String, Value> values = good();
        values.remove("id-card.cnp");

        Decision decision = Decider.decide(CAR_SALE, Facts.of(values, TODAY), ALL_YES);

        assertThat(decision.results())
                .filteredOn(r -> r.result() == Result.NOT_RUN)
                .extracting(RuleResult::id)
                .containsExactly("cnp-valid", "seller-is-applicant", "certificate-holder");
        assertThat(decision.escalations()).containsExactly(Escalation.FIELD_NOT_READ);
    }

    @Test
    void a_contract_the_model_finds_unsigned_goes_to_an_admin() {
        Map<String, ModelAnswer> answers = new HashMap<>(ALL_YES);
        answers.put("signed-by-both", new ModelAnswer.Given(false, "only the seller signed", 1));

        Decision decision = Decider.decide(CAR_SALE, Facts.of(good(), TODAY), answers);

        assertThat(decision.outcome()).isEqualTo(Outcome.WITH_ADMIN);
        assertThat(decision.reasons()).containsExactly("The contract may not be signed by both parties.");
    }

    private static Arguments scenario(String name, Outcome expected, Consumer<Map<String, Value>> change) {
        return Arguments.of(name, expected, change);
    }

    private static ModelAnswer yes() {
        return new ModelAnswer.Given(true, "as seen", 1);
    }

    private static Value text(String text) {
        return new Value.Text(text);
    }

    private static Value number(String number) {
        return new Value.Amount(new BigDecimal(number));
    }

    private static Value day(String day) {
        return new Value.Day(LocalDate.parse(day));
    }

    private static CaseType carSale() {
        var reader = new CaseTypeReader(resource("/contracts/case-type.schema.json"));
        var result = reader.read("car-sale/2.yaml", resource("/case-types/car-sale/2.yaml"));
        assertThat(result).isInstanceOf(CaseTypeReader.Result.Read.class);
        CaseType caseType = ((CaseTypeReader.Result.Read) result).caseType();
        assertThat(caseType.rules().fixed()).hasSize(12);
        assertThat(caseType.rules().model()).hasSize(4);
        return caseType;
    }

    private static String resource(String path) {
        try (InputStream in = Objects.requireNonNull(CarSaleDecisionsTest.class.getResourceAsStream(path), path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
