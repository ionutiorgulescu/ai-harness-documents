package lab.aidocuments.app.casetypes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import lab.aidocuments.app.TestDatabase;
import lab.aidocuments.core.casetypes.PublishedVersions.Loaded;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Published versions recorded in Postgres (ADR 0025), against the real migrations. The made-up case
 * types are named test-*, and removed after each test so a later start-up doesn't miss them.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class CaseTypeVersionLedgerTest {

    private static final String A = "a".repeat(64);
    private static final String B = "b".repeat(64);

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @Autowired
    CaseTypeVersionLedger ledger;

    @Autowired
    CaseTypeVersionRows rows;

    @Autowired
    CaseTypeProperties properties;

    @AfterEach
    void removeTestVersions() throws SQLException {
        // As the schema owner: the app's role can't delete from this table.
        try (Connection owner = TestDatabase.asOwner();
                Statement statement = owner.createStatement()) {
            statement.execute("DELETE FROM case_type_versions WHERE case_type_id LIKE 'test-%'");
        }
    }

    @Test
    void start_up_recorded_the_packed_versions_with_their_files_hash() throws IOException {
        String first =
                CaseTypeLoader.sha256(new ClassPathResource("case-types/car-sale/1.yaml").getContentAsByteArray());
        String second =
                CaseTypeLoader.sha256(new ClassPathResource("case-types/car-sale/2.yaml").getContentAsByteArray());

        assertThat(rows.findAll())
                .filteredOn(row -> row.caseTypeId().equals("car-sale"))
                .extracting(CaseTypeVersionRow::version, CaseTypeVersionRow::sha256)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(1, first), org.assertj.core.groups.Tuple.tuple(2, second));
    }

    @Test
    void an_edited_version_stops_the_api_and_names_the_next_file() {
        ledger.check(withPacked(new Loaded("test-sale", 1, A)));

        assertThatThrownBy(() -> ledger.check(withPacked(new Loaded("test-sale", 1, B))))
                .isInstanceOfSatisfying(
                        InvalidCaseTypes.class,
                        e -> assertThat(e.problems())
                                .singleElement()
                                .asString()
                                .startsWith("case-types/test-sale/1.yaml:1  /  changed since it was first loaded on ")
                                .endsWith("; a published version never changes, so put the change in "
                                        + "case-types/test-sale/2.yaml"));
    }

    @Test
    void a_removed_version_stops_the_api() {
        ledger.check(withPacked(new Loaded("test-sale", 1, A), new Loaded("test-sale", 2, B)));

        assertThatThrownBy(() -> ledger.check(withPacked(new Loaded("test-sale", 1, A))))
                .isInstanceOfSatisfying(
                        InvalidCaseTypes.class,
                        e -> assertThat(e.problems())
                                .singleElement()
                                .asString()
                                .startsWith("case-types/test-sale/2.yaml:1  /  is gone, but was first loaded on ")
                                .endsWith(" and applications may depend on it; restore it from git"));
    }

    @Test
    void a_new_version_next_to_an_old_one_is_recorded_and_the_old_one_kept() {
        ledger.check(withPacked(new Loaded("test-sale", 1, A)));
        CaseTypeVersionRow first = testRows().getFirst();

        ledger.check(withPacked(new Loaded("test-sale", 1, A), new Loaded("test-sale", 2, B)));

        assertThat(testRows())
                .extracting(CaseTypeVersionRow::version, CaseTypeVersionRow::sha256)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(1, A), org.assertj.core.groups.Tuple.tuple(2, B));
        assertThat(testRows()).contains(first);
    }

    @Test
    void the_apps_role_can_add_and_read_versions_but_never_change_or_remove_them() throws SQLException {
        try (Connection app = TestDatabase.asApp("documents");
                Statement statement = app.createStatement()) {
            statement.execute("INSERT INTO case_type_versions (case_type_id, version, sha256, first_loaded_at) "
                    + "VALUES ('test-sale', 1, '" + A + "', now())");
            assertThatThrownBy(() -> statement.execute("UPDATE case_type_versions SET sha256 = '" + B + "'"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("permission denied");
            assertThatThrownBy(() -> statement.execute("DELETE FROM case_type_versions"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("permission denied");
        }
    }

    @Test
    void the_database_refuses_a_second_row_for_the_same_version() {
        ledger.check(withPacked(new Loaded("test-sale", 1, A)));

        assertThatThrownBy(() -> rows.save(new CaseTypeVersionRow(null, "test-sale", 1, A, java.time.Instant.now())))
                .hasRootCauseMessage(
                        "ERROR: duplicate key value violates unique constraint \"case_type_versions_once\"\n"
                                + "  Detail: Key (case_type_id, version)=(test-sale, 1) already exists.");
    }

    /** The real packed files too, as at start-up: otherwise they would count as removed. */
    private List<Loaded> withPacked(Loaded... versions) {
        List<Loaded> all = new ArrayList<>(new CaseTypeLoader().load(properties).versions());
        all.addAll(List.of(versions));
        return all;
    }

    private List<CaseTypeVersionRow> testRows() {
        return rows.findAll().stream()
                .filter(row -> row.caseTypeId().startsWith("test-"))
                .toList();
    }
}
