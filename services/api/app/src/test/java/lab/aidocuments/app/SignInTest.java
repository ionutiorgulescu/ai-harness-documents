package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;

/**
 * Signing in and out against a real Keycloak with the repo's realm files (ADR 0019, 0021). Every
 * API response is also checked against the contract.
 */
// A fixed port, so Keycloak (started first) knows where to send back-channel logouts.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
class SignInTest {

    private static final MutableClock CLOCK = new MutableClock();

    @TestBean
    @SuppressWarnings("unused") // replaces the app's Clock bean; read through CLOCK
    private Clock clock;

    @LocalServerPort
    private int port;

    @Autowired
    private FindByIndexNameSessionRepository<? extends Session> storedSessions;

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
        TestKeycloak.register(registry);
    }

    static Clock clock() {
        return CLOCK;
    }

    private String api() {
        return "http://127.0.0.1:" + port;
    }

    private HttpResponse<String> get(Browser browser, String path) {
        return ApiContract.check("GET", browser.get(api() + path));
    }

    private Browser signedIn(String realm) {
        Browser browser = new Browser();
        boolean admin = realm.equals("admins");
        browser.signIn(
                api(),
                realm,
                admin ? TestKeycloak.newAdmin() : TestKeycloak.APPLICANT,
                admin ? TestKeycloak.ADMIN_PASSWORD : TestKeycloak.APPLICANT_PASSWORD);
        return browser;
    }

    @Test
    void without_a_session_everything_but_health_is_401() {
        Browser browser = new Browser();
        assertThat(get(browser, "/me").statusCode()).isEqualTo(401);
        assertThat(get(browser, "/applicant/ping").statusCode()).isEqualTo(401);
        assertThat(get(browser, "/admin/ping").statusCode()).isEqualTo(401);
        assertThat(browser.cookie("SESSION"))
                .as("no session is created for a refused request")
                .isEmpty();
    }

    @Test
    void an_applicant_signs_in_lands_on_their_applications_and_reaches_only_the_applicant_area() {
        Browser browser = new Browser();

        String landing = browser.signIn(api(), "applicants", TestKeycloak.APPLICANT, TestKeycloak.APPLICANT_PASSWORD);

        assertThat(landing).isEqualTo(TestKeycloak.WEB_ORIGIN + "/applications");
        HttpResponse<String> me = get(browser, "/me");
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(me.body()).contains("\"realm\":\"applicants\"", "\"name\":\"Ana Test\"", TestKeycloak.APPLICANT);
        assertThat(get(browser, "/applicant/ping").statusCode()).isEqualTo(204);
        assertThat(get(browser, "/admin/ping").statusCode()).isEqualTo(403);
    }

    @Test
    void register_opens_keycloaks_registration_form_for_applicants_only() {
        Browser browser = new Browser();

        String applicants = Browser.location(get(browser, "/oauth2/authorization/applicants?register"));
        String admins = Browser.location(get(browser, "/oauth2/authorization/admins?register"));

        assertThat(applicants).contains("prompt=create", "code_challenge=");
        assertThat(browser.get(applicants).body())
                .as("Keycloak's registration form")
                .contains("id=\"kc-register-form\"");
        assertThat(admins).doesNotContain("prompt=");
        assertThat(browser.get(admins).body())
                .as("the admins realm has no registration: its sign-in form")
                .contains("id=\"kc-form-login\"")
                .doesNotContain("kc-register-form");
    }

    @Test
    void an_admin_signs_in_lands_on_the_admin_page_and_reaches_only_the_admin_area() {
        Browser browser = new Browser();

        String landing = browser.signIn(api(), "admins", TestKeycloak.newAdmin(), TestKeycloak.ADMIN_PASSWORD);

        assertThat(landing).isEqualTo(TestKeycloak.WEB_ORIGIN + "/admin");
        assertThat(get(browser, "/me").body()).contains("\"realm\":\"admins\"");
        assertThat(get(browser, "/admin/ping").statusCode()).isEqualTo(204);
        assertThat(get(browser, "/applicant/ping").statusCode()).isEqualTo(403);
    }

    @Test
    void the_browser_never_gets_a_token_only_an_http_only_session_cookie() {
        Browser browser = new Browser();
        String callback = browser.signInUntilCallback(
                api(), "applicants", TestKeycloak.APPLICANT, TestKeycloak.APPLICANT_PASSWORD);

        HttpResponse<String> done = browser.get(Browser.toApi(callback, api()));

        assertThat(done.body()).isEmpty();
        assertThat(done.headers().allValues("Set-Cookie"))
                .anySatisfy(cookie -> assertThat(cookie).startsWith("SESSION=").contains("HttpOnly", "SameSite=Lax"));
        assertThat(done.headers().map().toString()).doesNotContain("eyJ"); // no JWT anywhere
    }

    @Test
    void signing_in_to_the_other_realm_replaces_the_session() throws SQLException {
        Browser browser = signedIn("applicants");
        String applicantSession = sessionId(browser);

        browser.signIn(api(), "admins", TestKeycloak.newAdmin(), TestKeycloak.ADMIN_PASSWORD);

        assertThat(get(browser, "/me").body()).contains("\"realm\":\"admins\"");
        assertThat(get(browser, "/applicant/ping").statusCode()).isEqualTo(403);
        assertThat(sessionId(browser)).isNotEqualTo(applicantSession);
        assertThat(maxInactiveSeconds(applicantSession))
                .as("the applicant session is gone")
                .isEmpty();
        // Only the admins realm's tokens are left in the session.
        Session session = storedSessions.findById(sessionId(browser));
        assertThat(session).isNotNull();
        Map<String, ?> clients = session.getAttribute(
                HttpSessionOAuth2AuthorizedClientRepository.class.getName() + ".AUTHORIZED_CLIENTS");
        assertThat(clients).isNotNull().containsOnlyKeys("admins");
    }

    @Test
    void each_realm_sets_its_own_idle_timeout() throws SQLException {
        assertThat(maxInactiveSeconds(sessionId(signedIn("applicants")))).contains(30 * 60);
        assertThat(maxInactiveSeconds(sessionId(signedIn("admins")))).contains(15 * 60);
    }

    @Test
    void a_session_ends_at_the_realms_maximum_lifetime_however_active() {
        Browser admin = signedIn("admins");

        CLOCK.advance(Duration.ofHours(7).plusMinutes(59));
        assertThat(get(admin, "/me").statusCode()).isEqualTo(200);

        CLOCK.advance(Duration.ofMinutes(1)); // 8 hours after signing in
        assertThat(get(admin, "/me").statusCode()).isEqualTo(401);
    }

    @Test
    void a_code_from_another_browser_signs_nobody_in() {
        Browser victim = new Browser();
        String callback = victim.signInUntilCallback(
                api(), "applicants", TestKeycloak.APPLICANT, TestKeycloak.APPLICANT_PASSWORD);

        Browser attacker = new Browser();
        String landing = Browser.location(ApiContract.check("GET", attacker.get(Browser.toApi(callback, api()))));

        assertThat(landing).isEqualTo(TestKeycloak.WEB_ORIGIN + "/?signInFailed");
        assertThat(get(attacker, "/me").statusCode()).isEqualTo(401);
    }

    @Test
    void signing_out_needs_the_csrf_token_and_ends_both_sessions() {
        Browser browser = signedIn("applicants");
        get(browser, "/me"); // any response carries the CSRF cookie

        HttpResponse<String> withoutToken = ApiContract.check("POST", browser.post(api() + "/logout", Map.of()));
        assertThat(withoutToken.statusCode()).isEqualTo(403);
        assertThat(withoutToken.body()).contains("X-XSRF-TOKEN");
        assertThat(get(browser, "/me").statusCode()).as("still signed in").isEqualTo(200);

        String token = browser.cookie("XSRF-TOKEN").orElseThrow();
        HttpResponse<String> signedOut =
                ApiContract.check("POST", browser.post(api() + "/logout", Map.of("X-XSRF-TOKEN", token)));
        assertThat(signedOut.statusCode()).isEqualTo(200);
        assertThat(get(browser, "/me").statusCode()).isEqualTo(401);

        // The web app opens the returned address: Keycloak ends its session and sends the browser
        // home. Signing in again then shows the login form instead of signing in silently.
        String signOutUrl = signedOut.body().replaceAll(".*\"signOutUrl\":\"([^\"]+)\".*", "$1");
        assertThat(signOutUrl).startsWith(TestKeycloak.url() + "/realms/applicants/protocol/openid-connect/logout");
        assertThat(Browser.location(browser.get(signOutUrl))).isEqualTo(TestKeycloak.WEB_ORIGIN + "/");
        String start = Browser.location(browser.get(api() + "/oauth2/authorization/applicants"));
        assertThat(browser.get(start).statusCode())
                .as("Keycloak asks for the password again")
                .isEqualTo(200);
    }

    @Test
    void signing_out_without_a_session_just_goes_home() {
        Browser browser = new Browser();
        get(browser, "/me");
        String token = browser.cookie("XSRF-TOKEN").orElseThrow();

        HttpResponse<String> signedOut =
                ApiContract.check("POST", browser.post(api() + "/logout", Map.of("X-XSRF-TOKEN", token)));

        assertThat(signedOut.body()).isEqualTo("{\"signOutUrl\":\"" + TestKeycloak.WEB_ORIGIN + "/\"}");
    }

    @Test
    void the_session_table_holds_no_readable_tokens_or_personal_data() throws SQLException {
        Browser browser = signedIn("applicants");

        try (Connection owner = TestDatabase.asOwner();
                PreparedStatement query = owner.prepareStatement(
                        "SELECT a.attribute_name, a.attribute_bytes FROM spring_session_attributes a"
                                + " JOIN spring_session s ON s.primary_id = a.session_primary_id"
                                + " WHERE s.session_id = ?")) {
            query.setString(1, sessionId(browser));
            try (ResultSet rows = query.executeQuery()) {
                List<String> names = new ArrayList<>();
                while (rows.next()) {
                    names.add(rows.getString(1));
                    byte[] stored = rows.getBytes(2);
                    assertThat(stored[0])
                            .as("format version of " + rows.getString(1))
                            .isEqualTo((byte) 1);
                    assertThat(new String(stored, StandardCharsets.ISO_8859_1))
                            .as(rows.getString(1))
                            .doesNotContain(TestKeycloak.APPLICANT, "Ana Test", "eyJ", "java.");
                }
                // The signed-in user, and Keycloak's tokens: in the session, not in the API's memory.
                assertThat(names)
                        .anyMatch(name -> name.equals("SPRING_SECURITY_CONTEXT"))
                        .anyMatch(name -> name.endsWith("AUTHORIZED_CLIENTS"));
            }
        }
    }

    @Test
    void ending_a_session_in_keycloak_ends_that_api_session_only() {
        // Earlier tests leave this person's other Keycloak sessions behind: take the new one.
        List<String> before = TestKeycloak.keycloakSessions("applicants", TestKeycloak.APPLICANT);
        Browser first = signedIn("applicants");
        List<String> firstKeycloakSessions =
                new ArrayList<>(TestKeycloak.keycloakSessions("applicants", TestKeycloak.APPLICANT));
        firstKeycloakSessions.removeAll(before);
        assertThat(firstKeycloakSessions).hasSize(1);
        String firstKeycloakSession = firstKeycloakSessions.getFirst();
        Browser second = signedIn("applicants"); // the same person, another browser

        TestKeycloak.endKeycloakSession("applicants", firstKeycloakSession);

        assertThat(eventuallyStatus(first, "/me", 401))
                .as("the first browser is signed out")
                .isEqualTo(401);
        assertThat(get(second, "/me").statusCode())
                .as("the other browser isn't")
                .isEqualTo(200);
    }

    @Test
    void a_forged_logout_token_is_refused_and_ends_nothing() {
        Browser browser = signedIn("applicants");
        // Unsigned ("alg": "none"), built here rather than written out, so it doesn't look like a
        // real token to the secret scan.
        Base64.Encoder base64 = Base64.getUrlEncoder().withoutPadding();
        String forged = base64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + base64.encodeToString("{\"sub\":\"anyone\"}".getBytes(StandardCharsets.UTF_8)) + ".";

        HttpResponse<String> response = ApiContract.check(
                "POST",
                new Browser()
                        .postForm(api() + "/logout/connect/back-channel/applicants", Map.of("logout_token", forged)));

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(get(browser, "/me").statusCode()).isEqualTo(200);
    }

    /** Keycloak's call back to the API runs alongside the admin request; wait briefly for it. */
    private int eventuallyStatus(Browser browser, String path, int expected) {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        int status;
        do {
            status = get(browser, path).statusCode();
        } while (status != expected && System.nanoTime() < deadline && pause());
        return status;
    }

    private static boolean pause() {
        try {
            Thread.sleep(100);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** The session id behind the browser's SESSION cookie (Spring Session base64-encodes it). */
    private static String sessionId(Browser browser) {
        String cookie = browser.cookie("SESSION").orElseThrow();
        return new String(Base64.getDecoder().decode(cookie), StandardCharsets.UTF_8);
    }

    private static Optional<Integer> maxInactiveSeconds(String sessionId) throws SQLException {
        try (Connection owner = TestDatabase.asOwner();
                PreparedStatement query = owner.prepareStatement(
                        "SELECT max_inactive_interval FROM spring_session WHERE session_id = ?")) {
            query.setString(1, sessionId);
            try (ResultSet rows = query.executeQuery()) {
                return rows.next() ? Optional.of(rows.getInt(1)) : Optional.empty();
            }
        }
    }
}
