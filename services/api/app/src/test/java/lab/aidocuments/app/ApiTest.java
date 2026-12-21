package lab.aidocuments.app;

import java.net.http.HttpResponse;
import java.time.Clock;
import lab.aidocuments.app.emails.Email;
import lab.aidocuments.app.emails.Emails;
import lab.aidocuments.app.outbox.OutboxRelay;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;

/**
 * The running API with a real database, Keycloak and LocalStack, shared by every test class that extends this:
 * one setup means Spring starts one context, on one port. Every response a test reads through
 * {@link #get} is also checked against the contract.
 */
// A fixed port, so Keycloak (started first) knows where to send back-channel logouts.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
abstract class ApiTest {

    static final MutableClock CLOCK = new MutableClock();

    @TestBean
    @SuppressWarnings("unused") // replaces the app's Clock bean; read through CLOCK
    private Clock clock;

    static final RecordingEmails EMAILS = new RecordingEmails();

    @TestBean
    @SuppressWarnings("unused") // replaces Brevo; read through EMAILS
    private Emails emails;

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
        TestKeycloak.register(registry);
        TestLocalStack.register(registry);
        TestGateway.register(registry);
    }

    static Clock clock() {
        return CLOCK;
    }

    static Emails emails() {
        return EMAILS;
    }

    String api() {
        return "http://127.0.0.1:" + port;
    }

    HttpResponse<String> get(Browser browser, String path) {
        return ApiContract.check("GET", browser.get(api() + path));
    }

    /** A browser signed in as this applicant. */
    Browser signedInAsApplicant(String username) {
        Browser browser = new Browser();
        browser.signIn(api(), "applicants", username, TestKeycloak.APPLICANT_PASSWORD);
        return browser;
    }

    Browser signedIn(String realm) {
        Browser browser = new Browser();
        boolean admin = realm.equals("admins");
        browser.signIn(
                api(),
                realm,
                admin ? TestKeycloak.newAdmin() : TestKeycloak.APPLICANT,
                admin ? TestKeycloak.ADMIN_PASSWORD : TestKeycloak.APPLICANT_PASSWORD);
        return browser;
    }

    /** Sends due outbox rows, a batch at a time, until the email to {@code to} has gone. */
    static Email emailedTo(OutboxRelay relay, String to) {
        for (int batch = 0; batch < 50; batch++) {
            var email =
                    EMAILS.sent().stream().filter(sent -> sent.to().equals(to)).findFirst();
            if (email.isPresent()) {
                return email.get();
            }
            if (relay.sendDue() == 0) {
                break;
            }
        }
        return EMAILS.sent().stream()
                .filter(sent -> sent.to().equals(to))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No email to " + to));
    }
}
