package lab.aidocuments.app.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Answers {@code POST /logout} once the session here is gone, with the address of Keycloak's
 * sign-out page ({@code { "signOutUrl": ... }}). The web app opens it: a {@code fetch} can't
 * follow a redirect to another site. Keycloak ends its session and sends the browser back to the
 * web app. Spring's own OIDC sign-out handler builds the same address but answers with a redirect.
 */
final class SignOut implements LogoutSuccessHandler {

    private final AuthProperties auth;
    private final ClientRegistrationRepository registrations;
    private final JsonMapper json;

    SignOut(AuthProperties auth, ClientRegistrationRepository registrations, JsonMapper json) {
        this.auth = auth;
        this.registrations = registrations;
        this.json = json;
    }

    @Override
    public void onLogoutSuccess(
            HttpServletRequest request, HttpServletResponse response, @Nullable Authentication authentication)
            throws IOException {
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), Map.of("signOutUrl", signOutUrl(authentication)));
    }

    private String signOutUrl(@Nullable Authentication authentication) {
        String home = auth.webPage("/");
        if (!(authentication instanceof OAuth2AuthenticationToken token)
                || !(token.getPrincipal() instanceof OidcUser user)) {
            return home; // there was no session: nothing to end at Keycloak
        }
        ClientRegistration registration = registrations.findByRegistrationId(token.getAuthorizedClientRegistrationId());
        @Nullable Object endSession = registration == null
                ? null
                : registration.getProviderDetails().getConfigurationMetadata().get("end_session_endpoint");
        if (endSession == null) {
            return home;
        }
        return UriComponentsBuilder.fromUriString(endSession.toString())
                .queryParam("id_token_hint", user.getIdToken().getTokenValue())
                .queryParam("post_logout_redirect_uri", home)
                .encode()
                .build()
                .toUriString();
    }
}
