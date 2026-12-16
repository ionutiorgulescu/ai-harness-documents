package lab.aidocuments.app.casetypes;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** A row of {@code case_type_versions} (V3): a loaded version and its file's SHA-256 (ADR 0025). */
@Table("case_type_versions")
record CaseTypeVersionRow(@Id @Nullable Long id, String caseTypeId, int version, String sha256, Instant firstLoadedAt) {

    /** Spring Data JDBC sets the generated id through this after an insert. */
    CaseTypeVersionRow withId(Long id) {
        return new CaseTypeVersionRow(id, caseTypeId, version, sha256, firstLoadedAt);
    }
}
