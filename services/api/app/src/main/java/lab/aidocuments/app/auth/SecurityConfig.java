package lab.aidocuments.app.auth;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.oidc.session.OidcSessionRegistry;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import tools.jackson.databind.json.JsonMapper;

/**
 * Who may call what (ADR 0019). The API is the web app's backend-for-frontend: it signs people in
 * with Keycloak, keeps the tokens, and gives the browser an HttpOnly session cookie. Like a NestJS
 * app with passport-openidconnect, express-session, csurf and a guard per route, in one place.
 *
 * <p>Everything not listed is refused, so a new endpoint is closed until it's added here.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET) // no HTTP, nothing to guard
class SecurityConfig {

    @Bean
    OidcSessionRegistry oidcSessionRegistry() {
        return new BackChannelLogout.NoSessionList();
    }

    @Bean
    SecurityFilterChain api(
            HttpSecurity http,
            AuthProperties auth,
            ClientRegistrationRepository registrations,
            JsonMapper json,
            Clock clock,
            FindByIndexNameSessionRepository<? extends Session> storedSessions,
            OAuth2AuthorizedClientRepository authorizedClients) {
        SessionLifetime lifetime = new SessionLifetime(auth, clock);
        http.authorizeHttpRequests(requests -> requests.requestMatchers("/actuator/health", "/actuator/health/**")
                        .permitAll()
                        .requestMatchers("/error")
                        .permitAll()
                        .requestMatchers("/me")
                        .authenticated()
                        .requestMatchers("/case-types", "/case-types/*")
                        .authenticated() // applicants pick one, admins review against it
                        .requestMatchers("/applications", "/applications/*", "/applications/*/documents/*")
                        .access(SessionRealm.required(Realm.APPLICANTS)) // an applicant's own (ADR 0027)
                        .requestMatchers("/applicant/**")
                        .access(SessionRealm.required(Realm.APPLICANTS))
                        .requestMatchers("/admin/**")
                        .access(SessionRealm.required(Realm.ADMINS))
                        .anyRequest()
                        .denyAll())
                // Signing in: GET /oauth2/authorization/{realm} (?register for Keycloak's registration
                // form), then Keycloak returns the browser to
                // /login/oauth2/code/{realm}. The session gets a new id (Spring's default protection
                // against session fixation) and the other realm's tokens are dropped: one realm per
                // browser (ADR 0021).
                .oauth2Login(login -> login.authorizationEndpoint(
                                start -> start.authorizationRequestResolver(new SignInRequests(registrations)))
                        .successHandler((request, response, authentication) -> {
                            Realm realm = SessionRealm.of(authentication).orElseThrow();
                            for (Realm other : Realm.values()) {
                                if (other != realm) {
                                    authorizedClients.removeAuthorizedClient(
                                            other.id(), authentication, request, response);
                                }
                            }
                            lifetime.start(request.getSession(), authentication);
                            response.sendRedirect(auth.webPage(auth.realm(realm).landingPath()));
                        })
                        .failureHandler((request, response, exception) ->
                                response.sendRedirect(auth.webPage("/?signInFailed"))))
                // Don't keep "the page you asked for" in a session: an API has no page to return
                // to, and it would create a session row for every request without one.
                .requestCache(cache -> cache.disable())
                .addFilterBefore(lifetime, SecurityContextHolderFilter.class)
                // CSRF for every request that changes something: the web app sends the XSRF-TOKEN
                // cookie's value back in the X-XSRF-TOKEN header (Spring's single-page-app setup).
                .csrf(csrf -> csrf.spa())
                // Keycloak tells the API when one of its sessions ends (signed out there, or ended
                // by an admin): POST /logout/connect/back-channel/{realm} with a signed token.
                .oidcLogout(logout -> logout.backChannel(
                        backChannel -> backChannel.logoutHandler(new BackChannelLogout(auth, storedSessions))))
                .logout(logout ->
                        logout.logoutUrl("/logout").logoutSuccessHandler(new SignOut(auth, registrations, json)))
                // An API answers 401/403 with a problem, instead of redirecting to a sign-in page.
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, exception) ->
                                Problems.write(json, request, response, HttpStatus.UNAUTHORIZED, "Sign in first."))
                        .accessDeniedHandler((request, response, exception) -> Problems.write(
                                json,
                                request,
                                response,
                                HttpStatus.FORBIDDEN,
                                exception instanceof CsrfException
                                        ? "Missing or wrong X-XSRF-TOKEN header."
                                        : "This session may not do that.")));
        return http.build();
    }
}
