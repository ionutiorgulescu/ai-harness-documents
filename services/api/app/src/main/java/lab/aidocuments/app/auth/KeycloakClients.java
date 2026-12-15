package lab.aidocuments.app.auth;

import java.util.Arrays;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;

/**
 * One OpenID Connect client registration per realm (ADR 0019).
 *
 * <p>Written out in code instead of {@code spring.security.oauth2.client.provider.*.issuer-uri},
 * which would fetch each realm's discovery document at start-up: then the service, its tests and
 * the CI image check couldn't start without Keycloak. The issuer is still set, so every ID token's
 * {@code iss} is checked: a token from the other realm is refused.
 */
@Configuration(proxyBeanMethods = false)
class KeycloakClients {

    @Bean
    ClientRegistrationRepository clientRegistrations(AuthProperties auth) {
        return new InMemoryClientRegistrationRepository(Arrays.stream(Realm.values())
                .map(realm -> registration(auth, realm))
                .toList());
    }

    static ClientRegistration registration(AuthProperties auth, Realm realm) {
        String issuer = auth.issuer(realm);
        String backchannel = auth.backchannelEndpoints(realm);
        return ClientRegistration.withRegistrationId(realm.id())
                .clientName(realm.id())
                .clientId(auth.clientId())
                .clientSecret(auth.realm(realm).clientSecret())
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                // Keycloak sends the browser back here, through the web app's origin.
                .redirectUri(auth.publicUrl() + "/login/oauth2/code/{registrationId}")
                .scope("openid", "profile", "email")
                .issuerUri(issuer)
                .authorizationUri(issuer + "/protocol/openid-connect/auth") // opened by the browser
                .tokenUri(backchannel + "/token") // called by this service
                .jwkSetUri(backchannel + "/certs")
                .userNameAttributeName(IdTokenClaimNames.SUB)
                // Used by sign-out to end the Keycloak session too.
                .providerConfigurationMetadata(
                        Map.of("end_session_endpoint", issuer + "/protocol/openid-connect/logout"))
                // PKCE as well as the client secret; the realm requires it too.
                .clientSettings(ClientRegistration.ClientSettings.builder()
                        .requireProofKey(true)
                        .build())
                .build();
    }
}
