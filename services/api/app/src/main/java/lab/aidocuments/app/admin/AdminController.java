package lab.aidocuments.app.admin;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * {@code /admin/applications}: HTTP in and out, nothing else, like a NestJS controller over a
 * service. SecurityConfig lets only admins-realm sessions reach {@code /admin/**}, as a guard on
 * the whole controller would; {@link AdminApplications} holds the rules.
 */
@RestController
class AdminController {

    private final AdminApplications applications;

    AdminController(AdminApplications applications) {
        this.applications = applications;
    }

    @GetMapping("/admin/applications")
    List<AdminViews.Summary> list(@RequestParam(defaultValue = "with-admin") Status status) {
        return applications.list(status);
    }

    @GetMapping("/admin/applications/{id}")
    AdminViews.Full get(@PathVariable UUID id, OAuth2AuthenticationToken authentication) {
        return applications
                .open(id, admin(authentication))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such application."));
    }

    /** The admin's Keycloak user id ({@code sub}). */
    private static String admin(OAuth2AuthenticationToken authentication) {
        return authentication.getPrincipal().getName();
    }
}
