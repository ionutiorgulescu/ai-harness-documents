package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Admins need a password and an authenticator app (ADR 0020), whatever happens to their account.
 * Only Keycloak is involved: these tests stop where Keycloak hands a one-time code back to the API,
 * which {@link SignInTest} covers from there.
 */
class AdminMfaTest {

    private static final String PASSWORD = "admin-mfa-test-password";
    private static final String CALLBACK = TestKeycloak.PUBLIC_URL + "/login/oauth2/code/admins";

    @Test
    void a_new_admin_sets_up_an_authenticator_before_getting_in() {
        String admin = newAdmin(false);
        Browser browser = new Browser();

        HttpResponse<String> afterPassword = password(browser, admin);

        String secret = setUpAuthenticator(browser, afterPassword);
        assertThat(secret).isNotBlank();
        assertThat(TestKeycloak.credentials("admins", admin, "otp")).hasSize(1);
    }

    @Test
    void the_repos_own_test_admin_must_set_up_an_authenticator_too() {
        Browser browser = new Browser();

        HttpResponse<String> afterPassword = password(browser, TestKeycloak.ADMIN, TestKeycloak.ADMIN_PASSWORD);

        assertThat(afterPassword.body()).contains("kc-totp-settings-form");
    }

    @Test
    void every_sign_in_after_that_asks_for_a_code_and_refuses_a_wrong_one() {
        String admin = newAdmin(false);
        String secret = setUpAuthenticator(admin);
        Browser browser = new Browser();

        HttpResponse<String> codePage = password(browser, admin);
        assertThat(codePage.statusCode()).as("asks for a code, no redirect yet").isEqualTo(200);
        String action = Browser.formAction(codePage.body(), "kc-otp-login-form");

        HttpResponse<String> wrong = browser.withinKeycloak(browser.postForm(action, Map.of("otp", "000000")));
        assertThat(wrong.statusCode()).as("a wrong code gets the form again").isEqualTo(200);
        HttpResponse<String> right = browser.postForm(
                Browser.formAction(wrong.body(), "kc-otp-login-form"), Map.of("otp", Totp.nextCode(secret)));
        assertThat(Browser.location(right)).startsWith(CALLBACK).contains("code=");
    }

    @Test
    void an_admin_whose_setup_was_cleared_still_cannot_get_in_with_a_password_alone() {
        String admin = newAdmin(true); // no authenticator, and no "set one up" action either

        HttpResponse<String> afterPassword = password(new Browser(), admin);

        assertThat(afterPassword.statusCode())
                .as("Keycloak must not hand out a code after the password alone")
                .isEqualTo(200);
        assertThat(afterPassword.body()).contains("kc-totp-settings-form");
    }

    @Test
    void an_admin_whose_authenticator_was_removed_must_set_one_up_again() {
        String admin = newAdmin(false);
        setUpAuthenticator(admin);
        for (String id : TestKeycloak.credentials("admins", admin, "otp")) {
            TestKeycloak.deleteCredential("admins", admin, id);
        }

        HttpResponse<String> afterPassword = password(new Browser(), admin);

        assertThat(afterPassword.statusCode())
                .as("Keycloak must not hand out a code after the password alone")
                .isEqualTo(200);
        assertThat(afterPassword.body()).contains("kc-totp-settings-form");
    }

    private static String newAdmin(boolean withoutRequiredActions) {
        String username = "admin-" + UUID.randomUUID() + "@example.test";
        TestKeycloak.createAdmin(username, PASSWORD, withoutRequiredActions);
        return username;
    }

    /**
     * Opens the admins' sign-in page, as the API's redirect does, and submits the password. Follows
     * Keycloak's redirects within Keycloak (to a required action, say), and stops at the page it
     * shows or at its redirect back to the API.
     */
    private static HttpResponse<String> password(Browser browser, String admin) {
        return password(browser, admin, PASSWORD);
    }

    private static HttpResponse<String> password(Browser browser, String admin, String password) {
        HttpResponse<String> loginPage = browser.get(authorizationUrl());
        assertThat(loginPage.statusCode()).as("Keycloak's sign-in page").isEqualTo(200);
        return browser.withinKeycloak(browser.postForm(
                Browser.formAction(loginPage.body(), "kc-form-login"),
                Map.of("username", admin, "password", password)));
    }

    /** A first sign-in that sets up the authenticator; returns its secret. */
    private static String setUpAuthenticator(String admin) {
        Browser browser = new Browser();
        return setUpAuthenticator(browser, password(browser, admin));
    }

    /** Completes Keycloak's "set up your authenticator" page; returns the secret it showed. */
    private static String setUpAuthenticator(Browser browser, HttpResponse<String> setupPage) {
        assertThat(setupPage.statusCode()).as("the authenticator setup page").isEqualTo(200);
        String secret = Browser.hiddenValue(setupPage.body(), "totpSecret");
        assertThat(Browser.location(browser.setUpAuthenticator(setupPage)))
                .startsWith(CALLBACK)
                .contains("code=");
        return secret;
    }

    /** What the API's redirect to Keycloak looks like: code flow, PKCE, the registered callback. */
    private static String authorizationUrl() {
        return TestKeycloak.url()
                + "/realms/admins/protocol/openid-connect/auth?response_type=code&client_id=documents-api"
                + "&scope=openid&state=test-state&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
                + "&code_challenge_method=S256&redirect_uri="
                + URLEncoder.encode(CALLBACK, StandardCharsets.UTF_8);
    }
}
