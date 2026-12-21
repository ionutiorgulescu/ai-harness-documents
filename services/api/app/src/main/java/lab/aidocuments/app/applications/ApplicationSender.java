package lab.aidocuments.app.applications;

import java.io.IOException;
import java.io.InputStream;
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
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sending an application (ADR 0027, 0031): the rules between the request and the stored rows. Like
 * a NestJS service the controller calls: it answers with what happened, and the controller turns
 * that into HTTP.
 */
@Service
class ApplicationSender {

    static final String APPLICATION_PART = "application";
    static final String DOCUMENT_PART = "document:";
    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    /** What sending came to; the controller's {@code switch} must handle each. */
    sealed interface Sent {}

    /** Stored, now or by an earlier send with the same key. */
    record Saved(ApplicationRow row) implements Sent {}

    /** Not stored: everything wrong with it. */
    record Invalid(List<ApplicationProblem> problems) implements Sent {
        Invalid {
            problems = List.copyOf(problems);
        }
    }

    /** Not stored: the form was drawn from a version that is no longer the latest (ADR 0025). */
    record Outdated() implements Sent {}

    /**
     * The request as sent: who sent it, the key, the {@code application} part's text and every
     * file part by name. Nothing is checked yet.
     */
    record Request(
            String subject,
            @Nullable String email,
            @Nullable String idempotencyKey,
            @Nullable String form,
            Map<String, List<MultipartFile>> parts) {
        Request {
            parts = Map.copyOf(parts);
        }
    }

    /** The {@code application} part, read but not yet checked against its case type. */
    private record Form(String caseTypeId, int version, JsonNode values) {}

    private final CaseTypes caseTypes;
    private final DocumentStore documents;
    private final ApplicationStore store;
    private final ApplicationRows rows;
    private final JsonMapper json;
    private final Clock clock;
    private final ApplicationsProperties settings;

    ApplicationSender(
            CaseTypes caseTypes,
            DocumentStore documents,
            ApplicationStore store,
            ApplicationRows rows,
            JsonMapper json,
            Clock clock,
            ApplicationsProperties settings) {
        this.caseTypes = caseTypes;
        this.documents = documents;
        this.store = store;
        this.rows = rows;
        this.json = json;
        this.clock = clock;
        this.settings = settings;
    }

    Sent send(Request request) throws IOException {
        List<ApplicationProblem> problems = new ArrayList<>();
        UUID key = uuid(request.idempotencyKey());
        if (key == null) {
            problems.add(new ApplicationProblem(
                    APPLICATION_PART, "The request needs an " + IDEMPOTENCY_KEY + " header: a UUID."));
            return new Invalid(problems);
        }
        // A repeat of a send that was saved: answered with that application, nothing stored again
        // (ADR 0031).
        var saved = rows.findByApplicantSubjectAndIdempotencyKey(request.subject(), key);
        if (saved.isPresent()) {
            return new Saved(saved.get());
        }
        Form form = form(request.form(), problems);
        if (form == null) {
            return new Invalid(problems);
        }
        CaseType caseType = caseTypes.latest(form.caseTypeId()).orElse(null);
        if (caseType == null) {
            problems.add(
                    new ApplicationProblem(APPLICATION_PART, "There is no case type \"" + form.caseTypeId() + "\"."));
            return new Invalid(problems);
        }
        if (form.version() != caseType.version()) {
            return new Outdated(); // new applications always use the latest version (ADR 0025)
        }

        Map<String, List<MultipartFile>> files = documentFiles(request.parts(), problems);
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
            return new Invalid(problems);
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
        String email = request.email(); // verified by Keycloak at registration
        ApplicationRow row = new ApplicationRow(
                id,
                request.subject(),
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
            return new Saved(rows.findByApplicantSubjectAndIdempotencyKey(request.subject(), key)
                    .orElseThrow(() -> e));
        }
        return new Saved(row);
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

    /** The {@code application} part's JSON: the case type, its version and the values. */
    private @Nullable Form form(@Nullable String text, List<ApplicationProblem> problems) {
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
            Map<String, List<MultipartFile>> parts, List<ApplicationProblem> problems) {
        Map<String, List<MultipartFile>> files = new LinkedHashMap<>();
        parts.forEach((name, named) -> {
            if (name.startsWith(DOCUMENT_PART)) {
                files.put(name.substring(DOCUMENT_PART.length()), named);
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

    /** What the outbox sends (ADR 0028): the application to the agent, and the email. */
    private List<OutboxRow> outbox(ApplicationRow row, CaseType caseType, Instant now) {
        List<OutboxRow> toSend = new ArrayList<>();
        toSend.add(OutboxRow.due(
                OutboxRow.TO_AGENT,
                new Jsonb(
                        json.writeValueAsString(Map.of("applicationId", row.id().toString()))),
                now));
        String email = row.applicantEmail();
        if (email != null) {
            toSend.add(OutboxRow.due(
                    OutboxRow.RECEIVED_EMAIL,
                    new Jsonb(json.writeValueAsString(Map.of(
                            "applicationId", row.id().toString(),
                            "to", email,
                            "caseTypeTitle", caseType.title()))),
                    now));
        }
        return toSend;
    }

    /** The form part as text: a browser's Blob arrives as a file part, curl's as a field. */
    static @Nullable String formText(@Nullable MultipartFile part, @Nullable String field) throws IOException {
        return part != null ? new String(part.getBytes(), StandardCharsets.UTF_8) : field;
    }
}
