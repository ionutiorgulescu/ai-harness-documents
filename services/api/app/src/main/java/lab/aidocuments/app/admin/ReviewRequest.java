package lab.aidocuments.app.admin;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The admin's decision, as the contract's ReviewRequest: Jackson picks the record by {@code
 * decision}, and Bean Validation checks the reason, so a bad request is a {@code 400} before any
 * code runs, like a NestJS DTO behind a {@code ValidationPipe}.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "decision")
@JsonSubTypes({
    @JsonSubTypes.Type(value = ReviewRequest.Approve.class, name = "approve"),
    @JsonSubTypes.Type(value = ReviewRequest.Reject.class, name = "reject")
})
sealed interface ReviewRequest {

    record Approve() implements ReviewRequest {}

    /** Why, for the applicant: shown on their page and in the email. */
    record Reject(@NotBlank @Size(max = 1000) String reason) implements ReviewRequest {}
}
