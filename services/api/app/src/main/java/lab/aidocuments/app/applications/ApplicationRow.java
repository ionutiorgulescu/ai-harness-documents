package lab.aidocuments.app.applications;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import lab.aidocuments.app.outbox.Jsonb;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

/**
 * A row of {@code applications} (V4) and its documents, saved and loaded together: one aggregate
 * (ADR 0026). The id is ours, made before the files go to S3, so the row is inserted explicitly.
 */
@Table("applications")
record ApplicationRow(
        @Id UUID id,
        String applicantSubject,
        // The account's verified address, for the decision emails (V7); null if it had none.
        @Nullable String applicantEmail,
        UUID idempotencyKey,
        String caseTypeId,
        int caseTypeVersion,
        String status,
        Jsonb formValues,
        Instant sentAt,
        @MappedCollection(idColumn = "application_id") Set<DocumentRow> documents) {

    ApplicationRow {
        documents = Set.copyOf(documents);
    }
}
