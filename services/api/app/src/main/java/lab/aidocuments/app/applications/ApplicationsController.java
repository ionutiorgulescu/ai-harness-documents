package lab.aidocuments.app.applications;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lab.aidocuments.app.outbox.Jsonb;
import lab.aidocuments.app.outbox.OutboxRow;
import lab.aidocuments.core.applications.ApplicationCheck;
import lab.aidocuments.core.applications.ApplicationProblem;
import lab.aidocuments.core.applications.FileType;
import lab.aidocuments.core.casetypes.CaseType;
import lab.aidocuments.core.casetypes.CaseTypes;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.relational.core.conversion.DbActionExecutionException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code /applications}: an applicant sends an application and reads their own (ADR 0027). Like a
 * NestJS controller with {@code FileFieldsInterceptor} and a validation pipe built from the case
 * type: the request is read here, checked by core, then stored.
 */
@RestController
class ApplicationsController {

    private static final String APPLICATION_PART = "application";
    private static final String DOCUMENT_PART = "document:";
    private static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final CaseTypes caseTypes;
    private final DocumentStore documents;
    private final ApplicationStore store;
    private final ApplicationRows rows;
    private final RejectionReasons reasons;
    private final JsonMapper json;
    private final Clock clock;
    private final ApplicationsProperties settings;

    ApplicationsController(
            CaseTypes caseTypes,
            DocumentStore documents,
            ApplicationStore store,
            ApplicationRows rows,
            RejectionReasons reasons,
            JsonMapper json,
            Clock clock,
            ApplicationsProperties settings) {
        this.caseTypes = caseTypes;
        this.documents = documents;
        this.store = store;
        this.rows = rows;
        this.reasons = reasons;
        this.json = json;
        this.clock = clock;
        this.settings = settings;
    }

    /** The request's {@code application} part, before it is checked. */
    private record Form(String caseTypeId, int version, JsonNode values) {}

    @PostMapping(path = "/applications", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<?> send(
            MultipartHttpServletRequest request,
            @RequestHeader(name = IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            OAuth2AuthenticationToken authentication)
            throws IOException {
        List<ApplicationProblem> problems = new ArrayList<>();
        UUID key = uuid(idempotencyKey);
        if (key == null) {
            problems.add(new ApplicationProblem(
                    APPLICATION_PART, "The request needs an " + IDEMPOTENCY_KEY + " header: a UUID."));
            return invalid(problems);
        }
        String subject = authentication.getPrincipal().getName(); // the Keycloak user id (`sub`)
        // A repeat of a send that was saved: answered with that application, nothing stored again
        // (ADR 0031).
        var saved = rows.findByApplicantSubjectAndIdempotencyKey(subject, key);
        if (saved.isPresent()) {
            return created(saved.get());
        }
        Form form = form(request, problems);
        if (form == null) {
            return invalid(problems);
        }
        CaseType caseType = caseTypes.latest(form.caseTypeId()).orElse(null);
        if (caseType == null) {
            problems.add(
                    new ApplicationProblem(APPLICATION_PART, "There is no case type \"" + form.caseTypeId() + "\"."));
            return invalid(problems);
        }
        if (form.version() != caseType.version()) {
            // New applications always use the latest version (ADR 0025).
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT, "The form has changed since you opened it: reload it and send again.");
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .body(problem);
        }

        Map<String, List<MultipartFile>> files = documentFiles(request, problems);
        List<ApplicationCheck.Upload> uploads = new ArrayList<>();
        files.forEach((documentId, parts) -> {
            for (MultipartFile part : parts) {
                uploads.add(new ApplicationCheck.Upload(documentId, part.getSize(), type(part)));
            }
        });
        ApplicationCheck.Result checked =
                ApplicationCheck.of(caseType, FormValues.read(form.values()), uploads, today());
        problems.addAll(checked.problems());
        if (!problems.isEmpty()) {
            return invalid(problems);
        }

        // Files first, then the rows: a failed save leaves files nothing points at, never rows
        // pointing at missing files (ADR 0027).
        UUID id = UUID.randomUUID();
        Set<DocumentRow> stored = new HashSet<>();
        for (Map.Entry<String, List<MultipartFile>> entry : files.entrySet()) {
            MultipartFile file = entry.getValue().getFirst(); // the check allowed exactly one
            stored.add(documents.put(id, entry.getKey(), file, Objects.requireNonNull(type(file))));
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS); // Postgres keeps microseconds
        OidcUser user = (OidcUser) authentication.getPrincipal();
        String email = user.getEmail(); // verified by Keycloak at registration
        ApplicationRow row = new ApplicationRow(
                id,
                subject,
                email == null || email.isBlank() ? null : email,
                key,
                caseType.id(),
                caseType.version(),
                "received",
                FormValues.write(json, checked.values()),
                now,
                stored);
        try {
            store.save(row, outbox(row, caseType, now));
        } catch (DataIntegrityViolationException | DbActionExecutionException e) {
            // The same key, sent twice at once: the other copy saved first. Its files are kept,
            // these become orphans (ADR 0031).
            return created(
                    rows.findByApplicantSubjectAndIdempotencyKey(subject, key).orElseThrow(() -> e));
        }
        return created(row);
    }

    private ResponseEntity<ApplicationViews.Full> created(ApplicationRow row) {
        return ResponseEntity.created(URI.create("/applications/" + row.id()))
                .body(ApplicationViews.full(row, caseTypeOf(row), List.of(), json));
    }

    private static @Nullable UUID uuid(@Nullable String text) {
        if (text == null) {
            return null;
        }
        try {
            UUID uuid = UUID.fromString(text.trim());
            // fromString also takes short forms such as 1-2-3-4-5; only the usual 36 characters pass.
            return uuid.toString().equalsIgnoreCase(text.trim()) ? uuid : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @GetMapping("/applications")
    List<ApplicationViews.Summary> list(OAuth2AuthenticationToken authentication) {
        String subject = authentication.getPrincipal().getName();
        return rows.findByApplicantSubjectOrderBySentAtDesc(subject).stream()
                .map(row -> ApplicationViews.summary(row, caseTypeOf(row)))
                .toList();
    }

    @GetMapping("/applications/{id}")
    ApplicationViews.Full get(@PathVariable UUID id, OAuth2AuthenticationToken authentication) {
        String subject = authentication.getPrincipal().getName();
        // Someone else's application is "not found" too, so ids can't be probed.
        ApplicationRow row = rows.findByIdAndApplicantSubject(id, subject)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such application."));
        return ApplicationViews.full(row, caseTypeOf(row), reasons.of(row.id()), json);
    }

    /** The {@code application} part: as a file part (a browser's Blob) or a plain field. */
    private @Nullable Form form(MultipartHttpServletRequest request, List<ApplicationProblem> problems)
            throws IOException {
        MultipartFile part = request.getFile(APPLICATION_PART);
        String text = part != null
                ? new String(part.getBytes(), StandardCharsets.UTF_8)
                : request.getParameter(APPLICATION_PART);
        if (text == null) {
            problems.add(new ApplicationProblem(APPLICATION_PART, "The request has no application part."));
            return null;
        }
        try {
            JsonNode node = json.readTree(text);
            JsonNode caseTypeId = node.path("caseTypeId");
            JsonNode version = node.path("version");
            JsonNode values = node.path("values");
            if (!caseTypeId.isString() || !version.isIntegralNumber() || !values.isObject()) {
                problems.add(new ApplicationProblem(
                        APPLICATION_PART, "The application part needs caseTypeId, version and values."));
                return null;
            }
            return new Form(caseTypeId.asString(), version.asInt(), values);
        } catch (JacksonException e) {
            problems.add(new ApplicationProblem(APPLICATION_PART, "The application part isn't valid JSON."));
            return null;
        }
    }

    /** The {@code document:<id>} parts, by document id; any other part is a problem. */
    private static Map<String, List<MultipartFile>> documentFiles(
            MultipartHttpServletRequest request, List<ApplicationProblem> problems) {
        Map<String, List<MultipartFile>> files = new LinkedHashMap<>();
        request.getMultiFileMap().forEach((name, parts) -> {
            if (name.startsWith(DOCUMENT_PART)) {
                files.put(name.substring(DOCUMENT_PART.length()), parts);
            } else if (!name.equals(APPLICATION_PART)) {
                problems.add(new ApplicationProblem(APPLICATION_PART, "Unexpected part \"" + name + "\"."));
            }
        });
        return files;
    }

    /** The file's type from its first bytes, never its name or the type the browser sent. */
    private static @Nullable FileType type(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return FileType.detect(in.readNBytes(FileType.HEAD_LENGTH));
        } catch (IOException e) {
            return null;
        }
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), settings.timeZone());
    }

    private CaseType caseTypeOf(ApplicationRow row) {
        return caseTypes
                .version(row.caseTypeId(), row.caseTypeVersion())
                .orElseThrow(() -> new IllegalStateException(
                        "case type " + row.caseTypeId() + " " + row.caseTypeVersion() + " isn't loaded"));
    }

    /** What the outbox sends (ADR 0028): the application to the agent, and the email. */
    private List<OutboxRow> outbox(ApplicationRow row, CaseType caseType, Instant now) {
        List<OutboxRow> rows = new ArrayList<>();
        rows.add(OutboxRow.due(
                OutboxRow.TO_AGENT,
                new Jsonb(
                        json.writeValueAsString(Map.of("applicationId", row.id().toString()))),
                now));
        String email = row.applicantEmail();
        if (email != null) {
            rows.add(OutboxRow.due(
                    OutboxRow.RECEIVED_EMAIL,
                    new Jsonb(json.writeValueAsString(Map.of(
                            "applicationId", row.id().toString(),
                            "to", email,
                            "caseTypeTitle", caseType.title()))),
                    now));
        }
        return rows;
    }

    private static ResponseEntity<ProblemDetail> invalid(List<ApplicationProblem> problems) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                problems.size() == 1
                        ? "The application has a problem."
                        : "The application has " + problems.size() + " problems.");
        problem.setProperty("problems", problems);
        return ResponseEntity.badRequest()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
