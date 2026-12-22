package lab.aidocuments.app.applications;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.DocumentType;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

/** Applications as the API answers them (the contract's Application and ApplicationSummary). */
final class ApplicationViews {

    private ApplicationViews() {}

    record CaseTypeRef(String id, int version, String title) {}

    record Summary(UUID id, CaseTypeRef caseType, String status, Instant sentAt) {}

    record SentDocument(String id, String title, String contentType, long sizeBytes) {}

    record Full(
            UUID id,
            CaseTypeRef caseType,
            String status,
            Instant sentAt,
            Map<String, Object> values,
            List<SentDocument> documents,
            List<Timelines.Step> timeline,
            // Only when rejected: the contract leaves it out otherwise.
            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable List<String> reasons) {}

    static Summary summary(ApplicationRow row, CaseType caseType) {
        return new Summary(row.id(), ref(caseType), row.status(), row.sentAt());
    }

    /**
     * Documents in the case type's order, each with its title from that version, the timeline, and
     * the reasons when it was rejected (empty otherwise).
     */
    static Full full(
            ApplicationRow row,
            CaseType caseType,
            List<Timelines.Step> timeline,
            List<String> reasons,
            JsonMapper json) {
        List<String> order = caseType.documents().stream().map(DocumentType::id).toList();
        List<SentDocument> documents = row.documents().stream()
                .sorted(Comparator.comparingInt(document -> order.indexOf(document.documentId())))
                .map(document -> new SentDocument(
                        document.documentId(),
                        title(caseType, document.documentId()),
                        document.contentType(),
                        document.sizeBytes()))
                .toList();
        return new Full(
                row.id(),
                ref(caseType),
                row.status(),
                row.sentAt(),
                FormValues.answer(json, row.formValues()),
                documents,
                List.copyOf(timeline),
                reasons.isEmpty() ? null : List.copyOf(reasons));
    }

    private static CaseTypeRef ref(CaseType caseType) {
        return new CaseTypeRef(caseType.id(), caseType.version(), caseType.title());
    }

    private static String title(CaseType caseType, String documentId) {
        return caseType.documents().stream()
                .filter(document -> document.id().equals(documentId))
                .map(DocumentType::title)
                .findFirst()
                .orElse(documentId);
    }
}
