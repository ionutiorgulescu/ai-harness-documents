package lab.aidocuments.app.applications;

import java.util.Optional;
import java.util.UUID;
import lab.aidocuments.app.files.DocumentFiles;
import lab.aidocuments.app.files.OpenFile;
import lab.aidocuments.app.files.StoredFile;
import org.springframework.stereotype.Service;

/**
 * An applicant's own files (ADR 0046): only from their own applications, and not logged, as it is
 * their own data.
 */
@Service
class OwnFiles {

    private final ApplicationRows rows;
    private final DocumentFiles files;

    OwnFiles(ApplicationRows rows, DocumentFiles files) {
        this.rows = rows;
        this.files = files;
    }

    /** The file, or empty when the application isn't theirs or has no such document. */
    Optional<OpenFile> open(UUID applicationId, String applicantSubject, String documentId) {
        return rows.findByIdAndApplicantSubject(applicationId, applicantSubject)
                .flatMap(row -> row.documents().stream()
                        .filter(document -> document.documentId().equals(documentId))
                        .findFirst())
                .map(document -> files.open(new StoredFile(
                        document.documentId(), document.s3Key(), document.contentType(), document.sizeBytes())));
    }
}
