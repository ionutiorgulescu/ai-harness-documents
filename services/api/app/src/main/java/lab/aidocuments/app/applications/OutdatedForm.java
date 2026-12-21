package lab.aidocuments.app.applications;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * {@code 409}: the form was drawn from a case-type version that is no longer the latest (ADR
 * 0025). Like a NestJS {@code ConflictException} subclass.
 */
class OutdatedForm extends ErrorResponseException {

    private static final long serialVersionUID = 1L;

    OutdatedForm() {
        super(
                HttpStatus.CONFLICT,
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.CONFLICT, "The form has changed since you opened it: reload it and send again."),
                null);
    }
}
