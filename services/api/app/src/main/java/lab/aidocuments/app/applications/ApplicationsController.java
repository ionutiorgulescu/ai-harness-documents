package lab.aidocuments.app.applications;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import lab.aidocuments.core.applications.ApplicationProblem;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.CaseTypes;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code /applications}: HTTP in and out, nothing else, like a NestJS controller over a service.
 * {@link ApplicationSender} holds the rules for sending; this turns each of its answers into a
 * response.
 */
@RestController
class ApplicationsController {

    private final ApplicationSender sender;
    private final ApplicationRows rows;
    private final RejectionReasons reasons;
    private final CaseTypes caseTypes;
    private final JsonMapper json;

    ApplicationsController(
            ApplicationSender sender,
            ApplicationRows rows,
            RejectionReasons reasons,
            CaseTypes caseTypes,
            JsonMapper json) {
        this.sender = sender;
        this.rows = rows;
        this.reasons = reasons;
        this.caseTypes = caseTypes;
        this.json = json;
    }

    @PostMapping(path = "/applications", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ApplicationViews.Full> send(
            MultipartHttpServletRequest request,
            @RequestHeader(name = ApplicationSender.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            OAuth2AuthenticationToken authentication)
            throws IOException {
        OidcUser user = (OidcUser) authentication.getPrincipal();
        var sent = sender.send(new ApplicationSender.Request(
                user.getName(), // the Keycloak user id (`sub`)
                user.getEmail(),
                idempotencyKey,
                ApplicationSender.formText(
                        request.getFile(ApplicationSender.APPLICATION_PART),
                        request.getParameter(ApplicationSender.APPLICATION_PART)),
                request.getMultiFileMap()));
        return switch (sent) {
            case ApplicationSender.Saved saved -> created(saved.row());
            case ApplicationSender.Invalid invalid -> throw invalid(invalid.problems());
            case ApplicationSender.Outdated _ -> throw outdated();
        };
    }

    @GetMapping("/applications")
    List<ApplicationViews.Summary> list(OAuth2AuthenticationToken authentication) {
        return rows.findByApplicantSubjectOrderBySentAtDesc(subject(authentication)).stream()
                .map(row -> ApplicationViews.summary(row, caseTypeOf(row)))
                .toList();
    }

    @GetMapping("/applications/{id}")
    ApplicationViews.Full get(@PathVariable UUID id, OAuth2AuthenticationToken authentication) {
        // Someone else's application is "not found" too, so ids can't be probed.
        return rows.findByIdAndApplicantSubject(id, subject(authentication))
                .map(row -> ApplicationViews.full(row, caseTypeOf(row), reasons.of(row.id()), json))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such application."));
    }

    private ResponseEntity<ApplicationViews.Full> created(ApplicationRow row) {
        return ResponseEntity.created(URI.create("/applications/" + row.id()))
                .body(ApplicationViews.full(row, caseTypeOf(row), List.of(), json));
    }

    /** Answered as {@code 400} problem JSON, like a NestJS {@code BadRequestException}. */
    private static ErrorResponseException invalid(List<ApplicationProblem> problems) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                problems.size() == 1
                        ? "The application has a problem."
                        : "The application has " + problems.size() + " problems.");
        problem.setProperty("problems", problems);
        return new ErrorResponseException(HttpStatus.BAD_REQUEST, problem, null);
    }

    /** Answered as {@code 409} problem JSON, like a NestJS {@code ConflictException}. */
    private static ErrorResponseException outdated() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "The form has changed since you opened it: reload it and send again.");
        return new ErrorResponseException(HttpStatus.CONFLICT, problem, null);
    }

    private CaseType caseTypeOf(ApplicationRow row) {
        return caseTypes
                .version(row.caseTypeId(), row.caseTypeVersion())
                .orElseThrow(() -> new IllegalStateException(
                        "case type " + row.caseTypeId() + " " + row.caseTypeVersion() + " isn't loaded"));
    }

    private static String subject(OAuth2AuthenticationToken authentication) {
        return authentication.getPrincipal().getName();
    }
}
