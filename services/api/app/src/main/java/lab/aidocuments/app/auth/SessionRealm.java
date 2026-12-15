package lab.aidocuments.app.auth;

import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/**
 * Which realm a session signed in to, and the rule that an area needs a session from its own
 * realm (ADR 0008). Checked on the realm, not on a role: an applicant given the wrong role by
 * mistake is still an applicant. Like a NestJS guard comparing {@code req.user.realm}.
 */
public final class SessionRealm {

    private SessionRealm() {}

    public static Optional<Realm> of(Authentication authentication) {
        return authentication instanceof OAuth2AuthenticationToken token
                ? Realm.fromId(token.getAuthorizedClientRegistrationId())
                : Optional.empty();
    }

    /** Allows only sessions from {@code realm}; anyone else gets 401 (no session) or 403. */
    static AuthorizationManager<RequestAuthorizationContext> required(Realm realm) {
        return (Supplier<? extends Authentication> authentication, RequestAuthorizationContext context) ->
                new AuthorizationDecision(
                        of(authentication.get()).filter(realm::equals).isPresent());
    }
}
