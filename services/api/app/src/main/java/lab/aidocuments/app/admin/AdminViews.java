package lab.aidocuments.app.admin;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Applications as admins see them (the contract's Admin* schemas, Review and RuleOutcome). */
final class AdminViews {

    private AdminViews() {}

    record CaseTypeRef(String id, int version, String title) {}

    /** An application in a list: no personal data, so listing isn't logged. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Summary(
            UUID id,
            CaseTypeRef caseType,
            String status,
            Instant sentAt,
            @Nullable Instant decidedAt,
            @Nullable List<String> sentToAdminBecause) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Full(
            UUID id,
            CaseTypeRef caseType,
            String status,
            Instant sentAt,
            // Present, and null when the account had no address (the contract allows null).
            @JsonInclude(JsonInclude.Include.ALWAYS) @Nullable String applicantEmail,

            Map<String, Object> values,
            List<Document> documents,
            @Nullable Decision decision,
            List<Rule> rules,
            @Nullable Review review) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Document(
            String id,
            String title,
            String contentType,
            long sizeBytes,
            @Nullable Reading reading) {}

    record Reading(String provider, String model, List<FieldReading> fields) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record FieldReading(
            String id,
            String status,
            @Nullable Object value,
            @Nullable String evidence,
            @Nullable Integer page,
            @Nullable String reason,
            @Nullable String detail) {}

    record Decision(String outcome, Instant decidedAt, List<String> escalations) {}

    /** One rule's result: fixed rules fill the first group of fields, model rules the second. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Rule(
            String id,
            String kind,
            String result,
            String ifFails,
            String reason,
            boolean sentToAdmin,
            @Nullable String check,
            @Nullable List<String> fields,
            @Nullable List<Object> values,
            @Nullable List<String> missing,
            @Nullable String document,
            @Nullable String question,
            @Nullable String answer,
            @Nullable String evidence,
            @Nullable Integer page,
            @Nullable String unsureReason) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Review(String decision, @Nullable String reason, Instant decidedAt) {}
}
