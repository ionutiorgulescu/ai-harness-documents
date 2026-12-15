package lab.aidocuments.app.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The two limits on a signed-in session, per realm (ADR 0021).
 *
 * <ul>
 *   <li><b>Idle:</b> on signing in, the session's inactivity timeout is set to the realm's;
 *       Spring Session then expires it.
 *   <li><b>Absolute:</b> the session remembers when it signed in, and this filter ends it once
 *       the realm's maximum has passed, however active it was. Keycloak's own maximum only
 *       applies when tokens are refreshed, so the API enforces it itself.
 * </ul>
 */
final class SessionLifetime extends OncePerRequestFilter {

    static final String REALM = "documents.realm";
    static final String SIGNED_IN_AT = "documents.signedInAt";

    private final AuthProperties auth;
    private final Clock clock;

    SessionLifetime(AuthProperties auth, Clock clock) {
        this.auth = auth;
        this.clock = clock;
    }

    /** Called once a sign-in succeeds, on the new session. */
    void start(HttpSession session, Authentication authentication) {
        Realm realm = SessionRealm.of(authentication).orElseThrow();
        session.setMaxInactiveInterval(
                Math.toIntExact(auth.realm(realm).idleTimeout().toSeconds()));
        session.setAttribute(REALM, realm.id());
        session.setAttribute(SIGNED_IN_AT, clock.instant().toString()); // text: stored as JSON
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && expired(session)) {
            session.invalidate(); // the request goes on as signed out, and gets 401 where it matters
        }
        chain.doFilter(request, response);
    }

    private boolean expired(HttpSession session) {
        @Nullable Object realmId = session.getAttribute(REALM);
        @Nullable Object signedInAt = session.getAttribute(SIGNED_IN_AT);
        if (!(realmId instanceof String id) || !(signedInAt instanceof String text)) {
            return false; // not signed in (yet)
        }
        Instant at = Instant.parse(text);
        return Realm.fromId(id)
                .map(realm ->
                        !clock.instant().isBefore(at.plus(auth.realm(realm).maxLifetime())))
                .orElse(true); // a realm we don't know any more: end it
    }
}
