package lab.aidocuments.app.areas;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Placeholders for the applicant and admin areas, until their features arrive (phases 4 and 8).
 * They prove the realm rule end to end: which session may reach which area is decided in
 * SecurityConfig, before these run.
 */
@RestController
class AreaPings {

    @GetMapping("/applicant/ping")
    ResponseEntity<Void> applicant() {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/admin/ping")
    ResponseEntity<Void> admin() {
        return ResponseEntity.noContent().build();
    }
}
