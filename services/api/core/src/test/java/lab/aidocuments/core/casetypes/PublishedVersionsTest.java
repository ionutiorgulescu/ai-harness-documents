package lab.aidocuments.core.casetypes;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import lab.aidocuments.core.casetypes.PublishedVersions.Comparison;
import lab.aidocuments.core.casetypes.PublishedVersions.Loaded;
import lab.aidocuments.core.casetypes.PublishedVersions.Recorded;
import org.junit.jupiter.api.Test;

class PublishedVersionsTest {

    private static final String A = "a".repeat(64);
    private static final String B = "b".repeat(64);
    private static final Instant MONDAY = Instant.parse("2026-12-14T09:00:00Z");

    @Test
    void nothing_recorded_yet_records_everything() {
        Comparison comparison = PublishedVersions.compare(List.of(), List.of(new Loaded("car-sale", 1, A)));

        assertThat(comparison.intact()).isTrue();
        assertThat(comparison.unrecorded()).containsExactly(new Loaded("car-sale", 1, A));
    }

    @Test
    void the_same_files_again_change_nothing() {
        Comparison comparison = PublishedVersions.compare(
                List.of(new Recorded("car-sale", 1, A, MONDAY)), List.of(new Loaded("car-sale", 1, A)));

        assertThat(comparison.intact()).isTrue();
        assertThat(comparison.unrecorded()).isEmpty();
    }

    @Test
    void a_new_version_next_to_an_old_one_is_recorded() {
        Comparison comparison = PublishedVersions.compare(
                List.of(new Recorded("car-sale", 1, A, MONDAY)),
                List.of(new Loaded("car-sale", 1, A), new Loaded("car-sale", 2, B)));

        assertThat(comparison.intact()).isTrue();
        assertThat(comparison.unrecorded()).containsExactly(new Loaded("car-sale", 2, B));
    }

    @Test
    void an_edited_version_is_changed() {
        Recorded first = new Recorded("car-sale", 1, A, MONDAY);
        Comparison comparison = PublishedVersions.compare(List.of(first), List.of(new Loaded("car-sale", 1, B)));

        assertThat(comparison.intact()).isFalse();
        assertThat(comparison.changed()).containsExactly(first);
        assertThat(comparison.unrecorded()).isEmpty();
    }

    @Test
    void a_removed_version_is_missing() {
        Recorded second = new Recorded("car-sale", 2, B, MONDAY);
        Comparison comparison = PublishedVersions.compare(
                List.of(new Recorded("car-sale", 1, A, MONDAY), second), List.of(new Loaded("car-sale", 1, A)));

        assertThat(comparison.intact()).isFalse();
        assertThat(comparison.missing()).containsExactly(second);
    }
}
