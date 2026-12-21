package lab.aidocuments.app.applications;

import java.util.List;
import lab.aidocuments.core.applications.ApplicationProblem;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * {@code 400}: everything wrong with a sent application, as problem JSON with a {@code problems}
 * list. Like a NestJS {@code BadRequestException} subclass: thrown, and Spring answers it.
 */
class InvalidApplication extends ErrorResponseException {

    private static final long serialVersionUID = 1L;

    InvalidApplication(List<ApplicationProblem> problems) {
        super(HttpStatus.BAD_REQUEST, problem(problems), null);
    }

    private static ProblemDetail problem(List<ApplicationProblem> problems) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                problems.size() == 1
                        ? "The application has a problem."
                        : "The application has " + problems.size() + " problems.");
        problem.setProperty("problems", List.copyOf(problems));
        return problem;
    }
}
