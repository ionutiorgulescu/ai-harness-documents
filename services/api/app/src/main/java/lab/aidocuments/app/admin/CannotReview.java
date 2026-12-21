package lab.aidocuments.app.admin;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * {@code 409}: the application isn't {@code with-admin}, so there is nothing to decide; nothing
 * changed. Like a NestJS {@code ConflictException} subclass.
 */
class CannotReview extends ErrorResponseException {

    private static final long serialVersionUID = 1L;

    CannotReview() {
        super(
                HttpStatus.CONFLICT,
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.CONFLICT, "This application isn't waiting for an admin: it's decided, or not yet."),
                null);
    }
}
