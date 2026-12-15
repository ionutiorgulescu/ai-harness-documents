package lab.aidocuments.core.casetypes;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One version of one process: the documents an application needs and the form the applicant
 * fills in. Never changes once published (ADR 0025).
 */
public record CaseType(
        String id,
        int version,
        String title,
        @Nullable String description,
        List<DocumentType> documents,
        List<Field> form) {

    public CaseType {
        documents = List.copyOf(documents);
        form = List.copyOf(form);
    }
}
