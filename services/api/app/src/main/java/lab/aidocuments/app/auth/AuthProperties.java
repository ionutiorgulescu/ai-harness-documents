package lab.aidocuments.app.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Sign-in settings ({@code documents.auth} in application.yaml), checked at start-up: like a
 * NestJS {@code ConfigModule} schema, the service refuses to start with a missing value.
 *
 * @param keycloakUrl Keycloak as browsers reach it; realms' issuers are built from it
 * @param keycloakBackchannelUrl Keycloak as this service reaches it (the same locally)
 * @param publicUrl this API as browsers reach it, through the web app's origin
 * @param webOrigin the web app, where people land after signing in or out
 * @param clientId the API's client id, the same in both realms
 * @param sessionKey encrypts sessions in Postgres: 32 random bytes, base64 (ADR 0021)
 */
@ConfigurationProperties("documents.auth")
@Validated
public record AuthProperties(
        @NotNull URI keycloakUrl,
        @NotNull URI keycloakBackchannelUrl,
        @NotNull URI publicUrl,
        @NotNull URI webOrigin,
        @NotBlank String clientId,
        @NotBlank String sessionKey,
        @Valid @NotNull RealmSettings applicants,
        @Valid @NotNull RealmSettings admins) {

    /**
     * One realm's settings.
     *
     * @param clientSecret the API's client secret in this realm
     * @param idleTimeout signed out after this long without a request
     * @param maxLifetime signed out this long after signing in, active or not
     * @param landingPath the web app page to land on after signing in
     */
    public record RealmSettings(
            @NotBlank String clientSecret,
            @NotNull Duration idleTimeout,
            @NotNull Duration maxLifetime,
            @NotBlank String landingPath) {}

    public RealmSettings realm(Realm realm) {
        return switch (realm) {
            case APPLICANTS -> applicants;
            case ADMINS -> admins;
        };
    }

    /** The realm's issuer, as written in its tokens: {@code http://127.0.0.1:8180/realms/admins}. */
    public String issuer(Realm realm) {
        return strip(keycloakUrl) + "/realms/" + realm.id();
    }

    /** The realm's OpenID Connect endpoints, as this service calls them. */
    public String backchannelEndpoints(Realm realm) {
        return strip(keycloakBackchannelUrl) + "/realms/" + realm.id() + "/protocol/openid-connect";
    }

    /** The web app's address for a path, e.g. {@code /admin}. */
    public String webPage(String path) {
        return strip(webOrigin) + path;
    }

    private static String strip(URI uri) {
        String value = uri.toString();
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
