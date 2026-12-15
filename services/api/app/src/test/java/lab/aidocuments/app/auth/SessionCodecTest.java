package lab.aidocuments.app.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;

/** What goes into the session table, and what comes back out (ADR 0021). */
class SessionCodecTest {

    private static final String KEY = key(1);
    private static final String EMAIL = "applicant@example.test";
    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    private final SessionCodec codec = new SessionCodec(KEY);

    private static String key(int fill) {
        byte[] bytes = new byte[32];
        java.util.Arrays.fill(bytes, (byte) fill);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static OidcIdToken idToken() {
        // Claims typed as Spring's ID token decoder types them: the issuer is a URL, lists are ArrayLists.
        return OidcIdToken.withTokenValue("eyJ.id-token.value")
                .claim("iss", issuer())
                .subject("2f3c")
                .audience(new ArrayList<>(List.of("documents-api"))) // as the JWT decoder builds it
                .issuedAt(NOW)
                .expiresAt(NOW.plusSeconds(300))
                .claim("sid", "keycloak-session")
                .claim("email", EMAIL)
                .claim("name", "Ana Test")
                .build();
    }

    private static URL issuer() {
        try {
            return URI.create("http://127.0.0.1:8180/realms/applicants").toURL();
        } catch (MalformedURLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static SecurityContextImpl signedIn() {
        DefaultOidcUser user = new DefaultOidcUser(List.of(new OidcUserAuthority(idToken())), idToken());
        return new SecurityContextImpl(
                new OAuth2AuthenticationToken(user, List.of(new SimpleGrantedAuthority("OIDC_USER")), "applicants"));
    }

    private static Map<String, OAuth2AuthorizedClient> authorizedClients() {
        ClientRegistration registration =
                KeycloakClients.registration(AuthPropertiesTestValues.local(), Realm.APPLICANTS);
        OAuth2AccessToken access = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER, "eyJ.access-token.value", NOW, NOW.plusSeconds(300));
        Map<String, OAuth2AuthorizedClient> clients = new HashMap<>();
        clients.put(
                "applicants",
                new OAuth2AuthorizedClient(
                        registration, "2f3c", access, new OAuth2RefreshToken("eyJ.refresh-token.value", NOW)));
        return clients;
    }

    @Test
    void every_kind_of_attribute_a_session_holds_comes_back_unchanged() {
        SecurityContextImpl context = (SecurityContextImpl) codec.decode(codec.encode(signedIn()));
        assertThat(context).isNotNull();
        OAuth2AuthenticationToken token = (OAuth2AuthenticationToken) context.getAuthentication();
        assertThat(token.getAuthorizedClientRegistrationId()).isEqualTo("applicants");
        assertThat(((DefaultOidcUser) token.getPrincipal()).getEmail()).isEqualTo(EMAIL);
        assertThat(((DefaultOidcUser) token.getPrincipal()).getIdToken().getClaimAsString("sid"))
                .isEqualTo("keycloak-session");

        @SuppressWarnings("unchecked")
        Map<String, OAuth2AuthorizedClient> clients =
                (Map<String, OAuth2AuthorizedClient>) codec.decode(codec.encode(authorizedClients()));
        assertThat(clients).isNotNull();
        assertThat(clients.get("applicants").getRefreshToken()).isNotNull();

        OAuth2AuthorizationRequest request = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("http://127.0.0.1:8180/realms/applicants/protocol/openid-connect/auth")
                .clientId("documents-api")
                .state("state")
                .attributes(Map.of("registration_id", "applicants"))
                .build();
        assertThat(codec.decode(codec.encode(request))).isInstanceOf(OAuth2AuthorizationRequest.class);

        assertThat(codec.decode(codec.encode("applicants"))).isEqualTo("applicants");
        assertThat(codec.decode(codec.encode(NOW.toString()))).isEqualTo(NOW.toString());
    }

    @Test
    void the_stored_bytes_show_no_tokens_or_personal_data() {
        for (Object attribute : List.of(signedIn(), authorizedClients())) {
            String stored = new String(codec.encode(attribute), StandardCharsets.ISO_8859_1);
            assertThat(stored).doesNotContain(EMAIL, "Ana Test", "eyJ", "token");
        }
    }

    @Test
    void the_same_value_is_stored_differently_each_time() {
        assertThat(codec.encode("applicants")).isNotEqualTo(codec.encode("applicants"));
    }

    @Test
    void a_changed_row_is_refused() {
        byte[] stored = codec.encode(signedIn());
        stored[stored.length / 2] ^= 1;
        assertThat(codec.decode(stored)).isNull();
    }

    @Test
    void a_row_written_with_another_key_is_refused() {
        assertThat(new SessionCodec(key(2)).decode(codec.encode(signedIn()))).isNull();
    }

    @Test
    void a_row_in_spring_sessions_default_format_is_refused() {
        assertThat(codec.decode(new byte[] {(byte) 0xAC, (byte) 0xED, 0, 5, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13}))
                .isNull(); // a Java serialization header
    }

    @Test
    void a_key_of_the_wrong_length_stops_the_service_starting() {
        assertThatThrownBy(() -> new SessionCodec(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("32 bytes");
    }
}
