package lab.aidocuments.app;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.io.IOException;
import java.net.ServerSocket;
import java.util.List;
import java.util.UUID;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.Container.ExecResult;

/**
 * A real Keycloak for the tests, started once and shared, with the same realm files as local
 * development (infra/keycloak/realms, copied to the test classpath by the build). Like
 * {@link TestDatabase}: no fake identity provider, so the tests sign in the way people do.
 */
public final class TestKeycloak {

    /** The web app's origin the realms redirect to. Nothing listens there: tests follow by hand. */
    static final String WEB_ORIGIN = "http://127.0.0.1:5174";

    /** Where browsers reach the API through the web app; tests swap it for the API's own address. */
    static final String PUBLIC_URL = WEB_ORIGIN + "/api";

    static final String APPLICANT = "applicant@example.test";
    static final String APPLICANT_PASSWORD = "applicant-test-password";
    static final String ADMIN = "admin@example.test";
    static final String ADMIN_PASSWORD = "admin-test-password";

    private static final String APPLICANTS_SECRET = "applicants-test-secret";
    private static final String ADMINS_SECRET = "admins-test-secret";

    /**
     * The port the API listens on in these tests, chosen before Keycloak starts: Keycloak calls
     * the API back (back-channel logout), so the realm files need the address at import.
     */
    static final int API_PORT = freePort();

    private static final KeycloakContainer KEYCLOAK = started();

    private TestKeycloak() {}

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static KeycloakContainer started() {
        // Lets containers reach this machine's API_PORT as host.testcontainers.internal.
        Testcontainers.exposeHostPorts(API_PORT);
        // Started once, shared by every test; Testcontainers stops it when the run ends.
        @SuppressWarnings("resource")
        KeycloakContainer keycloak = new KeycloakContainer(
                        ComposeImages.of("keycloak").asCanonicalNameString())
                .withRealmImportFiles("/realms/applicants.json", "/realms/admins.json")
                // The realm files' ${...} placeholders.
                .withEnv("WEB_ORIGIN", WEB_ORIGIN)
                .withEnv("API_BACKCHANNEL_URL", "http://host.testcontainers.internal:" + API_PORT)
                .withEnv("KEYCLOAK_APPLICANTS_CLIENT_SECRET", APPLICANTS_SECRET)
                .withEnv("KEYCLOAK_ADMINS_CLIENT_SECRET", ADMINS_SECRET)
                .withEnv("KEYCLOAK_TEST_APPLICANT_PASSWORD", APPLICANT_PASSWORD)
                .withEnv("KEYCLOAK_TEST_ADMIN_PASSWORD", ADMIN_PASSWORD)
                .withEnv("BREVO_SMTP_LOGIN", "") // no emails are sent in these tests
                .withEnv("BREVO_SMTP_KEY", "")
                .withEnv("EMAIL_FROM", "no-reply@example.test"); // an address, or Keycloak won't start
        keycloak.start();
        connectAdminCli(keycloak);
        return keycloak;
    }

    /** Lets the tests manage Keycloak as its administrator would, through its admin CLI. */
    private static void connectAdminCli(KeycloakContainer keycloak) {
        kcadm(
                keycloak,
                "config",
                "credentials",
                "--server",
                "http://localhost:8080",
                "--realm",
                "master",
                "--user",
                keycloak.getAdminUsername(),
                "--password",
                keycloak.getAdminPassword());
    }

    private static String kcadm(KeycloakContainer keycloak, String... args) {
        String[] command = new String[args.length + 3];
        command[0] = "/opt/keycloak/bin/kcadm.sh";
        System.arraycopy(args, 0, command, 1, args.length);
        command[args.length + 1] = "--config";
        command[args.length + 2] = "/tmp/kcadm.config";
        try {
            ExecResult result = keycloak.execInContainer(command);
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("kcadm " + args[0] + " failed: " + result.getStderr());
            }
            return result.getStdout();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** The URL browsers (here: the tests) use for Keycloak; also its issuer. */
    static String url() {
        return KEYCLOAK.getAuthServerUrl();
    }

    /** The ids of a person's current Keycloak sessions. */
    static List<String> keycloakSessions(String realm, String username) {
        String output = kcadm(
                KEYCLOAK,
                "get",
                "users/" + userId(realm, username) + "/sessions",
                "-r",
                realm,
                "--fields",
                "id",
                "--format",
                "csv",
                "--noquotes");
        return output.lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
    }

    /** What an admin does in Keycloak's console: Sessions, then Sign out on one session. */
    static void endKeycloakSession(String realm, String sessionId) {
        kcadm(KEYCLOAK, "delete", "sessions/" + sessionId, "-r", realm);
    }

    /**
     * A new applicant with a verified email, password {@link #APPLICANT_PASSWORD}: someone other
     * than {@link #APPLICANT}, for tests about whose applications are whose.
     */
    static String newApplicant() {
        String username = "applicant-" + UUID.randomUUID() + "@example.test";
        kcadm(
                KEYCLOAK,
                "create",
                "users",
                "-r",
                "applicants",
                "-s",
                "username=" + username,
                "-s",
                "email=" + username,
                "-s",
                "firstName=Other",
                "-s",
                "lastName=Applicant",
                "-s",
                "emailVerified=true",
                "-s",
                "enabled=true");
        kcadm(
                KEYCLOAK,
                "set-password",
                "-r",
                "applicants",
                "--username",
                username,
                "--new-password",
                APPLICANT_PASSWORD);
        return username;
    }

    /**
     * A new admin, password {@link #ADMIN_PASSWORD}, who sets up an authenticator at the first
     * sign-in. A code can't be used twice, so tests that sign an admin in use a fresh one each time.
     */
    static String newAdmin() {
        String username = "admin-" + UUID.randomUUID() + "@example.test";
        createAdmin(username, ADMIN_PASSWORD, false);
        return username;
    }

    /**
     * Creates an admin the way someone does in Keycloak's console: profile, verified email and a
     * password. Keycloak adds the realm's default required actions (setting up TOTP) by itself;
     * {@code withoutRequiredActions} then removes them, like an admin clearing them by mistake.
     */
    static void createAdmin(String username, String password, boolean withoutRequiredActions) {
        kcadm(
                KEYCLOAK,
                "create",
                "users",
                "-r",
                "admins",
                "-s",
                "username=" + username,
                "-s",
                "email=" + username,
                "-s",
                "firstName=Test",
                "-s",
                "lastName=Admin",
                "-s",
                "emailVerified=true",
                "-s",
                "enabled=true");
        kcadm(KEYCLOAK, "set-password", "-r", "admins", "--username", username, "--new-password", password);
        if (withoutRequiredActions) {
            kcadm(
                    KEYCLOAK,
                    "update",
                    "users/" + userId("admins", username),
                    "-r",
                    "admins",
                    "-s",
                    "requiredActions=[]");
        }
    }

    /** The ids of a person's stored credentials of one type, e.g. {@code otp}. */
    static List<String> credentials(String realm, String username, String type) {
        String csv = kcadm(
                KEYCLOAK,
                "get",
                "users/" + userId(realm, username) + "/credentials",
                "-r",
                realm,
                "--fields",
                "id,type",
                "--format",
                "csv",
                "--noquotes");
        return csv.lines()
                .map(line -> line.strip().split(","))
                .filter(fields -> fields.length == 2 && fields[1].equals(type))
                .map(fields -> fields[0])
                .toList();
    }

    /** What someone with console access does: Credentials, then Delete on one of them. */
    static void deleteCredential(String realm, String username, String credentialId) {
        kcadm(KEYCLOAK, "delete", "users/" + userId(realm, username) + "/credentials/" + credentialId, "-r", realm);
    }

    private static String userId(String realm, String username) {
        return kcadm(
                        KEYCLOAK,
                        "get",
                        "users",
                        "-r",
                        realm,
                        "-q",
                        "username=" + username,
                        "--fields",
                        "id",
                        "--format",
                        "csv",
                        "--noquotes")
                .strip();
    }

    public static void register(DynamicPropertyRegistry registry) {
        registry.add("server.port", () -> API_PORT);
        registry.add("documents.auth.keycloak-url", TestKeycloak::url);
        registry.add("documents.auth.keycloak-backchannel-url", TestKeycloak::url);
        registry.add("documents.auth.public-url", () -> PUBLIC_URL);
        registry.add("documents.auth.web-origin", () -> WEB_ORIGIN);
        registry.add("documents.auth.applicants.client-secret", () -> APPLICANTS_SECRET);
        registry.add("documents.auth.admins.client-secret", () -> ADMINS_SECRET);
    }
}
