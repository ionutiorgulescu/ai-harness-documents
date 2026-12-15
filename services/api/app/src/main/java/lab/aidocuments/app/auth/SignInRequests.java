package lab.aidocuments.app.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;

/**
 * Builds the redirect to Keycloak when someone starts signing in at
 * {@code /oauth2/authorization/{realm}}. Spring's resolver does the work (state, nonce, PKCE);
 * this one adds {@code ?register}: an applicant who asks for it lands on Keycloak's registration
 * form instead of the sign-in form, through OpenID Connect's {@code prompt=create}.
 *
 * <p>In NestJS terms: the options passed to {@code passport-openidconnect}'s {@code authenticate()}
 * per request, like {@code { prompt: 'create' }} on a "Register" route.
 */
final class SignInRequests implements OAuth2AuthorizationRequestResolver {

    static final String REGISTER = "register";
    private static final String BASE_URI = "/oauth2/authorization";

    private final OAuth2AuthorizationRequestResolver signIn;
    private final OAuth2AuthorizationRequestResolver register;

    SignInRequests(ClientRegistrationRepository registrations) {
        this.signIn = new DefaultOAuth2AuthorizationRequestResolver(registrations, BASE_URI);
        DefaultOAuth2AuthorizationRequestResolver registering =
                new DefaultOAuth2AuthorizationRequestResolver(registrations, BASE_URI);
        registering.setAuthorizationRequestCustomizer(
                request -> request.additionalParameters(parameters -> parameters.put("prompt", "create")));
        this.register = registering;
    }

    @Override
    public @Nullable OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        OAuth2AuthorizationRequest plain = signIn.resolve(request);
        return wantsRegistration(request, plain) ? register.resolve(request) : plain;
    }

    @Override
    public @Nullable OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registrationId) {
        OAuth2AuthorizationRequest plain = signIn.resolve(request, registrationId);
        return wantsRegistration(request, plain) ? register.resolve(request, registrationId) : plain;
    }

    /** Only applicants register themselves (ADR 0009); for admins the flag changes nothing. */
    private static boolean wantsRegistration(HttpServletRequest request, @Nullable OAuth2AuthorizationRequest plain) {
        return plain != null
                && request.getParameter(REGISTER) != null
                && Realm.APPLICANTS.id().equals(plain.getAttribute(OAuth2ParameterNames.REGISTRATION_ID));
    }
}
