package lab.aidocuments.app.admin;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lab.aidocuments.app.aws.AwsProperties;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

/**
 * What admins can do with applications (ADR 0043, 0044). The rule that a view of personal data is
 * logged before it is read lives here, so every way in follows it.
 */
@Service
class AdminApplications {

    /** A file on its way to an admin: read it once, then close it. */
    record OpenFile(String name, String contentType, long sizeBytes, ResponseInputStream<GetObjectResponse> content) {}

    private final AdminReads reads;
    private final AccessLog log;
    private final S3Client s3;
    private final String bucket;

    AdminApplications(AdminReads reads, AccessLog log, S3Client s3, AwsProperties aws) {
        this.reads = reads;
        this.log = log;
        this.s3 = s3;
        this.bucket = aws.bucket();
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
            return new OpenFile(
                    documentId + extension(file.contentType()),
                    file.contentType(),
                    file.sizeBytes(),
                    s3.getObject(request -> request.bucket(bucket).key(file.s3Key())));
        });
    }

    private static String extension(String contentType) {
        return switch (contentType) {
            case "application/pdf" -> ".pdf";
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            default -> "";
        };
    }
}
