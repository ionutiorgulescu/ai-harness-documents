package lab.aidocuments.app.admin;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
    private final Reviews reviews;

    AdminController(AdminApplications applications, Reviews reviews) {
        this.applications = applications;
        this.reviews = reviews;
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

    /**
     * The file as uploaded, streamed through the API (ADR 0044): shown in the browser, never
     * stored by it.
     */
    @GetMapping("/admin/applications/{id}/documents/{documentId}")
    ResponseEntity<InputStreamResource> document(
            @PathVariable UUID id, @PathVariable String documentId, OAuth2AuthenticationToken authentication) {
        return applications
                .openDocument(id, documentId, admin(authentication))
                .map(file -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(file.contentType()))
                        .contentLength(file.sizeBytes())
                        .cacheControl(CacheControl.noStore())
                        .header(
                                "Content-Disposition",
                                ContentDisposition.inline()
                                        .filename(file.name())
                                        .build()
                                        .toString())
                        .body(new InputStreamResource(file.content())))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such document."));
    }

    /** Approve, or reject with a reason; the first decision wins (ADR 0043). */
    @PostMapping("/admin/applications/{id}/review")
    ResponseEntity<AdminViews.Review> review(
            @PathVariable UUID id,
            @Valid @RequestBody ReviewRequest request,
            OAuth2AuthenticationToken authentication) {
        return switch (reviews.decide(id, admin(authentication), request)) {
            case Reviews.Saved saved ->
                ResponseEntity.status(HttpStatus.CREATED).body(saved.review());
            case Reviews.NotWithAdmin _ -> throw new CannotReview();
            case Reviews.NoSuchApplication _ ->
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such application.");
        };
    }

    /** The admin's Keycloak user id ({@code sub}). */
    private static String admin(OAuth2AuthenticationToken authentication) {
        return authentication.getPrincipal().getName();
    }
}
