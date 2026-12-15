package lab.aidocuments.app.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.oidc.authentication.logout.OidcLogoutToken;
import org.springframework.security.oauth2.client.oidc.session.OidcSessionInformation;
import org.springframework.security.oauth2.client.oidc.session.OidcSessionRegistry;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;

/**
 * When a Keycloak session ends (signed out in Keycloak, or ended by an admin there), Keycloak
 * posts a signed logout token to {@code /logout/connect/back-channel/{realm}}, and the API ends
 * the sessions that came from it (ADR 0021). Spring Security checks the token first: signature,
 * issuer, audience, and that it is a logout token.
 *
 * <p>Spring's own handler keeps a list of sessions in memory and signs each out by calling the
 * API over HTTP. Sessions already live in Postgres, indexed by the person's id, so this looks
 * them up there and deletes those from the same Keycloak session ({@code sid}). Like a NestJS
 * webhook controller that deletes matching rows from the session store.
 */
final class BackChannelLogout implements LogoutHandler {

    private static final Logger log = LoggerFactory.getLogger(BackChannelLogout.class);

    private final AuthProperties auth;
    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    BackChannelLogout(AuthProperties auth, FindByIndexNameSessionRepository<? extends Session> sessions) {
        this.auth = auth;
        this.sessions = sessions;
    }

    @Override
    public void logout(
            HttpServletRequest request, HttpServletResponse response, @Nullable Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof OidcLogoutToken token)) {
            return;
        }
        Optional<Realm> realm = realmOf(token);
        String subject = token.getSubject();
        if (realm.isEmpty() || subject == null) {
            log.warn("A logout token without a known issuer or a subject; nothing ended");
            return;
        }
        int ended = 0;
        for (var entry : sessions.findByPrincipalName(subject).entrySet()) {
            if (cameFrom(entry.getValue(), realm.get(), token.getSessionId())) {
                sessions.deleteById(entry.getKey());
                ended++;
            }
        }
        log.info(
                "Keycloak ended a session in {}: {} API session(s) ended",
                realm.get().id(),
                ended);
    }

    private Optional<Realm> realmOf(OidcLogoutToken token) {
        String issuer = String.valueOf(token.getIssuer());
        return Arrays.stream(Realm.values())
                .filter(realm -> auth.issuer(realm).equals(issuer))
                .findFirst();
    }

    /** From this realm and, when the token names one, this Keycloak session. */
    private static boolean cameFrom(Session session, Realm realm, @Nullable String keycloakSession) {
        @Nullable SecurityContext context =
                session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        if (context == null
                || !(context.getAuthentication() instanceof OAuth2AuthenticationToken signedIn)
                || !SessionRealm.of(signedIn).equals(Optional.of(realm))) {
            return false;
        }
        return keycloakSession == null
                || (signedIn.getPrincipal() instanceof OidcUser user
                        && Objects.equals(keycloakSession, user.getIdToken().getClaimAsString("sid")));
    }

    /**
     * Replaces Spring's in-memory list of sessions, which would grow with every sign-in: the
     * sessions are found in Postgres instead.
     */
    static final class NoSessionList implements OidcSessionRegistry {

        @Override
        public void saveSessionInformation(OidcSessionInformation info) {}

        @Override
        public @Nullable OidcSessionInformation removeSessionInformation(String clientSessionId) {
            return null;
        }

        @Override
        public Iterable<OidcSessionInformation> removeSessionInformation(OidcLogoutToken logoutToken) {
            return List.of();
        }
    }
}
