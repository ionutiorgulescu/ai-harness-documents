package lab.aidocuments.core.casetypes;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One version of one process: the documents an application needs, the form the applicant fills
 * in, and the rules the agent checks. Never changes once published (ADR 0025).
 */
public record CaseType(
        String id,
        int version,
        String title,
        @Nullable String description,
        List<DocumentType> documents,
        List<Field> form,
        Rules rules) {

    public CaseType {
        documents = List.copyOf(documents);
        form = List.copyOf(form);
    }

    /** A case type without rules. */
    public CaseType(
            String id,
            int version,
            String title,
            @Nullable String description,
            List<DocumentType> documents,
            List<Field> form) {
        this(id, version, title, description, documents, form, Rules.NONE);
    }
}
