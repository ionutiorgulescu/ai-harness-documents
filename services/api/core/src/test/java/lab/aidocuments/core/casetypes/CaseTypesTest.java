package lab.aidocuments.core.casetypes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class CaseTypesTest {

    private static CaseType caseType(String id, int version) {
        var document = new DocumentType("doc", "Doc", null, List.of("application/pdf"), 5, List.of());
        return new CaseType(id, version, id + " v" + version, null, List.of(document), List.of());
    }

    private final CaseTypes caseTypes =
            CaseTypes.of(List.of(caseType("car-sale", 2), caseType("bike-sale", 1), caseType("car-sale", 1)));

    @Test
    void new_applications_get_the_highest_version() {
        assertThat(caseTypes.latest()).extracting(CaseType::title).containsExactly("bike-sale v1", "car-sale v2");
        assertThat(caseTypes.latest("car-sale")).map(CaseType::version).contains(2);
    }

    @Test
    void any_version_can_still_be_found_for_old_applications() {
        assertThat(caseTypes.version("car-sale", 1)).map(CaseType::title).contains("car-sale v1");
        assertThat(caseTypes.version("car-sale", 3)).isEmpty();
        assertThat(caseTypes.latest("boat-sale")).isEmpty();
    }

    @Test
    void lists_every_version_in_order() {
        assertThat(caseTypes.all())
                .extracting(CaseType::title)
                .containsExactly("bike-sale v1", "car-sale v1", "car-sale v2");
    }

    @Test
    void the_same_version_twice_is_refused() {
        assertThatThrownBy(() -> CaseTypes.of(List.of(caseType("car-sale", 1), caseType("car-sale", 1))))
                .hasMessageContaining("car-sale version 1 appears twice");
    }
}
