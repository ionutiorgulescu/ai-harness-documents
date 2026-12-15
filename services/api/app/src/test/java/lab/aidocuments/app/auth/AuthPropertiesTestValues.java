package lab.aidocuments.app.auth;

import java.net.URI;
import java.time.Duration;
import java.util.Base64;

/** Settings for unit tests, with the local development values. */
final class AuthPropertiesTestValues {

    private AuthPropertiesTestValues() {}

    static AuthProperties local() {
        URI keycloak = URI.create("http://127.0.0.1:8180");
        return new AuthProperties(
                keycloak,
                keycloak,
                URI.create("http://127.0.0.1:5174/api"),
                URI.create("http://127.0.0.1:5174"),
                "documents-api",
                Base64.getEncoder().encodeToString(new byte[32]),
                new AuthProperties.RealmSettings(
                        "applicants-secret", Duration.ofMinutes(30), Duration.ofHours(10), "/"),
                new AuthProperties.RealmSettings(
                        "admins-secret", Duration.ofMinutes(15), Duration.ofHours(8), "/admin"));
    }
}
