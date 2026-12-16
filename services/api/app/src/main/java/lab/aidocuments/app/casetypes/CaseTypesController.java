package lab.aidocuments.app.casetypes;

import java.util.List;
import lab.aidocuments.core.casetypes.CaseTypes;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * {@code GET /case-types} and {@code GET /case-types/{id}}: the forms one can apply with, each at
 * its latest version (ADR 0025). Read from the case types loaded at start-up; any signed-in person.
 */
@RestController
class CaseTypesController {

    private final CaseTypes caseTypes;

    CaseTypesController(CaseTypes caseTypes) {
        this.caseTypes = caseTypes;
    }

    @GetMapping("/case-types")
    List<CaseTypeViews.Summary> list() {
        return caseTypes.latest().stream().map(CaseTypeViews::summary).toList();
    }

    @GetMapping("/case-types/{id}")
    CaseTypeViews.Full get(@PathVariable String id) {
        return caseTypes
                .latest(id)
                .map(CaseTypeViews::full)
                .orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "No case type has the id \"" + id + "\"."));
    }
}
