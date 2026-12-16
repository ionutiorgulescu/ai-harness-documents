package lab.aidocuments.core.casetypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Compares the case-type files loaded now with the versions recorded before (ADR 0025). A recorded
 * version must still be there with the same bytes; a version not seen before is new and gets
 * recorded.
 */
public final class PublishedVersions {

    private PublishedVersions() {}

    /** A version as loaded now: which case type, which version, and the SHA-256 of its file. */
    public record Loaded(String caseTypeId, int version, String sha256) {
        public String key() {
            return caseTypeId + "/" + version;
        }
    }

    /** A version as recorded, and when it was first loaded. */
    public record Recorded(String caseTypeId, int version, String sha256, Instant firstLoadedAt) {
        public String key() {
            return caseTypeId + "/" + version;
        }
    }

    /** What to record, and what has changed or gone since it was recorded. */
    public record Comparison(List<Loaded> unrecorded, List<Recorded> changed, List<Recorded> missing) {
        public Comparison {
            unrecorded = List.copyOf(unrecorded);
            changed = List.copyOf(changed);
            missing = List.copyOf(missing);
        }

        public boolean intact() {
            return changed.isEmpty() && missing.isEmpty();
        }
    }

    public static Comparison compare(Collection<Recorded> recorded, Collection<Loaded> loaded) {
        Map<String, Loaded> byKey = loaded.stream().collect(Collectors.toMap(Loaded::key, Function.identity()));
        Map<String, Recorded> recordedByKey =
                recorded.stream().collect(Collectors.toMap(Recorded::key, Function.identity()));
        List<Recorded> changed = new ArrayList<>();
        List<Recorded> missing = new ArrayList<>();
        for (Recorded version : recorded) {
            Loaded now = byKey.get(version.key());
            if (now == null) {
                missing.add(version);
            } else if (!now.sha256().equals(version.sha256())) {
                changed.add(version);
            }
        }
        List<Loaded> unrecorded = loaded.stream()
                .filter(version -> !recordedByKey.containsKey(version.key()))
                .toList();
        return new Comparison(unrecorded, changed, missing);
    }
}
