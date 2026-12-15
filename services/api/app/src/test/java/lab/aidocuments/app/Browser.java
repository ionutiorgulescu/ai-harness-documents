package lab.aidocuments.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * One browser for the tests: its own cookie jar, and redirects followed by hand so each step can
 * be checked. Signing in goes through Keycloak's real login form, as a person would.
 */
final class Browser {

    private static final Pattern LOGIN_FORM = Pattern.compile("<form[^>]*id=\"kc-form-login\"[^>]*>");
    private static final Pattern ACTION = Pattern.compile("action=\"([^\"]+)\"");

    private final CookieManager cookies = new LocalhostCookies();
    private final HttpClient http = HttpClient.newBuilder()
            .cookieHandler(cookies)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    HttpResponse<String> get(String url) {
        return send(HttpRequest.newBuilder(URI.create(url)).GET().build());
    }

    HttpResponse<String> post(String url, Map<String, String> headers) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url)).POST(HttpRequest.BodyPublishers.noBody());
        headers.forEach(request::header);
        return send(request.build());
    }

    HttpResponse<String> postForm(String url, Map<String, String> fields) {
        String body = fields.entrySet().stream()
                .map(field -> encode(field.getKey()) + "=" + encode(field.getValue()))
                .collect(Collectors.joining("&"));
        return send(HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build());
    }

    Optional<String> cookie(String name) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals(name))
                .map(HttpCookie::getValue)
                .findFirst();
    }

    static String location(HttpResponse<?> response) {
        assertThat(response.statusCode())
                .as("a redirect from " + response.uri())
                .isEqualTo(302);
        return response.headers().firstValue("Location").orElseThrow();
    }

    /**
     * Starts signing in at the API, and stops at Keycloak's redirect back with a one-time code.
     * Returns that redirect's URL, as the browser would open it (through the web app's origin).
     */
    String signInUntilCallback(String api, String realm, String username, String password) {
        HttpResponse<String> start = ApiContract.check("GET", get(api + "/oauth2/authorization/" + realm));
        HttpResponse<String> loginPage = get(location(start));
        assertThat(loginPage.statusCode()).as("Keycloak's sign-in page").isEqualTo(200);
        HttpResponse<String> afterPassword =
                postForm(loginFormAction(loginPage.body()), Map.of("username", username, "password", password));
        return location(afterPassword);
    }

    /** Signs in to a realm, and returns the web app page the API sends the browser to. */
    String signIn(String api, String realm, String username, String password) {
        String callback = signInUntilCallback(api, realm, username, password);
        HttpResponse<String> done = ApiContract.check("GET", get(toApi(callback, api)));
        return location(done);
    }

    /** The callback URL goes through the web app's origin; the test calls the API directly. */
    static String toApi(String callback, String api) {
        assertThat(callback).startsWith(TestKeycloak.PUBLIC_URL);
        return api + callback.substring(TestKeycloak.PUBLIC_URL.length());
    }

    private static String loginFormAction(String html) {
        Matcher form = LOGIN_FORM.matcher(html);
        assertThat(form.find()).as("Keycloak's login form").isTrue();
        Matcher action = ACTION.matcher(form.group());
        assertThat(action.find()).isTrue();
        return action.group(1).replace("&amp;", "&");
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /**
     * Browsers treat http://localhost and 127.0.0.1 as secure, so they send {@code Secure} cookies
     * there (Keycloak marks its login cookies so). Java's cookie jar doesn't; this one does the
     * same as a browser, for local addresses only.
     */
    private static final class LocalhostCookies extends CookieManager {

        LocalhostCookies() {
            super(null, CookiePolicy.ACCEPT_ALL);
        }

        @Override
        public void put(URI uri, Map<String, List<String>> headers) throws IOException {
            if (!isLocal(uri)) {
                super.put(uri, headers);
                return;
            }
            Map<String, List<String>> relaxed = new HashMap<>(headers);
            relaxed.replaceAll((name, values) -> name != null && name.equalsIgnoreCase("Set-Cookie")
                    ? values.stream()
                            .map(value -> value.replaceAll("(?i);\\s*Secure(?=;|$)", ""))
                            .toList()
                    : values);
            super.put(uri, relaxed);
        }

        private static boolean isLocal(URI uri) {
            return "localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost());
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
