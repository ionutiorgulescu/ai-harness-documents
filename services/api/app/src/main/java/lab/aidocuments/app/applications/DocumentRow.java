package lab.aidocuments.app.applications;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** A row of {@code application_documents} (V4): one file sent, where it is in S3, and its hash. */
@Table("application_documents")
record DocumentRow(
        @Id @Nullable Long id, String documentId, String s3Key, String contentType, long sizeBytes, String sha256) {

    /** Spring Data JDBC sets the generated id through this after an insert. */
    DocumentRow withId(Long id) {
        return new DocumentRow(id, documentId, s3Key, contentType, sizeBytes, sha256);
    }
}
