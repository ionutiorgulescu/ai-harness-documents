package lab.aidocuments.app.casetypes;

import java.util.List;
import org.springframework.data.repository.Repository;

/**
 * The recorded case-type versions. Only reading and adding: a recorded version is never changed or
 * removed, and the database refuses it too (V3, ADR 0026).
 */
interface CaseTypeVersionRows extends Repository<CaseTypeVersionRow, Long> {

    List<CaseTypeVersionRow> findAll();

    /** Inserts, as long as {@code row.id()} is null. */
    CaseTypeVersionRow save(CaseTypeVersionRow row);
}
