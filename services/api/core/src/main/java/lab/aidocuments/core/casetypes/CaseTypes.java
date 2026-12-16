package lab.aidocuments.core.casetypes;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;

/** Every loaded version of every case type, looked up by id and version. Immutable. */
public final class CaseTypes {

    private final Map<String, NavigableMap<Integer, CaseType>> byId;

    private CaseTypes(Map<String, NavigableMap<Integer, CaseType>> byId) {
        this.byId = byId;
    }

    public static CaseTypes of(Collection<CaseType> caseTypes) {
        Map<String, NavigableMap<Integer, CaseType>> byId = new TreeMap<>();
        for (CaseType caseType : caseTypes) {
            CaseType previous =
                    byId.computeIfAbsent(caseType.id(), id -> new TreeMap<>()).put(caseType.version(), caseType);
            if (previous != null) {
                throw new IllegalArgumentException(
                        "case type " + caseType.id() + " version " + caseType.version() + " appears twice");
            }
        }
        byId.replaceAll((id, versions) -> java.util.Collections.unmodifiableNavigableMap(versions));
        return new CaseTypes(Map.copyOf(byId));
    }

    /** The highest version of each case type, which new applications use (ADR 0025), by id. */
    public List<CaseType> latest() {
        return byId.values().stream()
                .map(versions -> versions.lastEntry().getValue())
                .sorted(Comparator.comparing(CaseType::id))
                .toList();
    }

    public Optional<CaseType> latest(String id) {
        return Optional.ofNullable(byId.get(id))
                .map(versions -> versions.lastEntry().getValue());
    }

    public Optional<CaseType> version(String id, int version) {
        return Optional.ofNullable(byId.get(id)).map(versions -> versions.get(version));
    }

    /** Every version of every case type, by id then version. */
    public List<CaseType> all() {
        return byId.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .flatMap(entry -> entry.getValue().values().stream())
                .toList();
    }
}
