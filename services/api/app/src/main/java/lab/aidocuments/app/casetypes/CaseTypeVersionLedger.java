package lab.aidocuments.app.casetypes;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import lab.aidocuments.core.casetypes.PublishedVersions;
import lab.aidocuments.core.casetypes.PublishedVersions.Comparison;
import lab.aidocuments.core.casetypes.PublishedVersions.Loaded;
import lab.aidocuments.core.casetypes.PublishedVersions.Recorded;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.relational.core.conversion.DbActionExecutionException;
import org.springframework.stereotype.Component;

/**
 * Holds the loaded case-type files to what was recorded before (ADR 0025): a published version
 * that changed or is gone stops the API, naming the file; a version not seen before is recorded.
 */
@Component
class CaseTypeVersionLedger {

    private final CaseTypeVersionRows rows;
    private final Clock clock;

    CaseTypeVersionLedger(CaseTypeVersionRows rows, Clock clock) {
        this.rows = rows;
        this.clock = clock;
    }

    void check(Collection<Loaded> loaded) {
        Comparison comparison = compare(loaded);
        boolean raced = false;
        for (Loaded version : comparison.unrecorded()) {
            try {
                rows.save(new CaseTypeVersionRow(
                        null, version.caseTypeId(), version.version(), version.sha256(), clock.instant()));
            } catch (DbActionExecutionException e) {
                // Another API instance, starting at the same moment, recorded it first.
                if (!(e.getCause() instanceof DuplicateKeyException)) {
                    throw e;
                }
                raced = true;
            }
        }
        if (raced) {
            comparison = compare(loaded);
        }
        if (!comparison.intact()) {
            throw new InvalidCaseTypes(problems(comparison, loaded));
        }
    }

    private Comparison compare(Collection<Loaded> loaded) {
        List<Recorded> recorded = rows.findAll().stream()
                .map(row -> new Recorded(row.caseTypeId(), row.version(), row.sha256(), row.firstLoadedAt()))
                .toList();
        return PublishedVersions.compare(recorded, loaded);
    }

    private static List<FileProblem> problems(Comparison comparison, Collection<Loaded> loaded) {
        List<FileProblem> problems = new ArrayList<>();
        for (Recorded version : comparison.changed()) {
            int next = loaded.stream()
                            .filter(other -> other.caseTypeId().equals(version.caseTypeId()))
                            .mapToInt(Loaded::version)
                            .max()
                            .orElse(version.version())
                    + 1;
            problems.add(new FileProblem(
                    file(version.caseTypeId(), version.version()),
                    1,
                    "/",
                    "changed since it was first loaded on " + day(version)
                            + "; a published version never changes, so put the change in "
                            + file(version.caseTypeId(), next)));
        }
        for (Recorded version : comparison.missing()) {
            problems.add(new FileProblem(
                    file(version.caseTypeId(), version.version()),
                    1,
                    "/",
                    "is gone, but was first loaded on " + day(version)
                            + " and applications may depend on it; restore it from git"));
        }
        return problems;
    }

    private static String file(String caseTypeId, int version) {
        return "case-types/" + caseTypeId + "/" + version + ".yaml";
    }

    private static String day(Recorded version) {
        return version.firstLoadedAt().atZone(ZoneOffset.UTC).toLocalDate().toString();
    }
}
