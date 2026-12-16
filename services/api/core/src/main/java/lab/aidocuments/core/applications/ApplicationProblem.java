package lab.aidocuments.core.applications;

/**
 * Something wrong with an application, in plain words for the applicant. {@code at} is where:
 * {@code values.<field id>} or {@code documents.<document id>}, as the API contract says.
 */
public record ApplicationProblem(String at, String message) {

    static ApplicationProblem value(String fieldId, String message) {
        return new ApplicationProblem("values." + fieldId, message);
    }

    static ApplicationProblem document(String documentId, String message) {
        return new ApplicationProblem("documents." + documentId, message);
    }
}
