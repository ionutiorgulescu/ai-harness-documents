package lab.aidocuments.app.applications;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/**
 * Applications, by applicant. Reading only: new ones are inserted by {@link ApplicationStore}, and
 * nothing changes or removes them (V4, ADR 0026).
 */
interface ApplicationRows extends Repository<ApplicationRow, UUID> {

    List<ApplicationRow> findByApplicantSubjectOrderBySentAtDesc(String applicantSubject);

    Optional<ApplicationRow> findByIdAndApplicantSubject(UUID id, String applicantSubject);

    /** The application an earlier send with this key saved (ADR 0031). */
    Optional<ApplicationRow> findByApplicantSubjectAndIdempotencyKey(String applicantSubject, UUID idempotencyKey);
}
