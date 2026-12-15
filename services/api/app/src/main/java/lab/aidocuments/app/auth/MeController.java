package lab.aidocuments.app.auth;

import java.util.Objects;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /me}: who is signed in, and to which realm. The web app never reads a token. */
@RestController
class MeController {

    record Me(String realm, String name, String email) {}

    @GetMapping("/me")
    Me me(OAuth2AuthenticationToken authentication) {
        OidcUser user = (OidcUser) authentication.getPrincipal();
        String email = Objects.requireNonNullElse(user.getEmail(), "");
        String name = Objects.requireNonNullElse(user.getFullName(), email);
        return new Me(authentication.getAuthorizedClientRegistrationId(), name, email);
    }
}
