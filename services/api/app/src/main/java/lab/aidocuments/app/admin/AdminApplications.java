package lab.aidocuments.app.admin;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lab.aidocuments.app.files.DocumentFiles;
import lab.aidocuments.app.files.OpenFile;
import org.springframework.stereotype.Service;

/**
 * What admins can do with applications (ADR 0043, 0044). The rule that a view of personal data is
 * logged before it is read lives here, so every way in follows it.
 */
@Service
class AdminApplications {

    private final AdminReads reads;
    private final AccessLog log;
    private final DocumentFiles files;

    AdminApplications(AdminReads reads, AccessLog log, DocumentFiles files) {
        this.reads = reads;
        this.log = log;
        this.files = files;
    }

    /** The applications in a status; no personal data, so nothing is logged. */
    List<AdminViews.Summary> list(Status status) {
        return reads.list(status);
    }

    /** One application for {@code admin} to review, logged first; empty when there is none. */
    Optional<AdminViews.Full> open(UUID id, String admin) {
        if (!reads.exists(id)) {
            return Optional.empty(); // nothing shown, so nothing to log
        }
        log.record(admin, AccessLog.Action.OPENED_APPLICATION, id, null);
        return reads.application(id);
    }

    /**
     * One uploaded file for {@code admin}, logged first, then streamed from S3 as it comes, never
     * held whole in memory; empty when the application or the document is unknown.
     */
    Optional<OpenFile> openDocument(UUID id, String documentId, String admin) {
        return reads.file(id, documentId).map(file -> {
            log.record(admin, AccessLog.Action.OPENED_DOCUMENT, id, documentId);
            return files.open(file);
        });
    }
}
