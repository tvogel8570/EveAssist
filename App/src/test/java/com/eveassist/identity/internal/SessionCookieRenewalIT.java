package com.eveassist.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * The browser counts the cookie's 30 days from when it was last sent, so it has to be sent again while the session is in
 * use. Over real HTTP, because MockMvc leaves Spring Session's filter out.
 */
@Import(TestSignIn.class)
class SessionCookieRenewalIT extends IntegrationTest {

    private static final String THIRTY_DAYS = "Max-Age=" + Duration.ofDays(30).toSeconds();

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void aSignedInRequestSendsTheSameCookieAgainForThirtyDays() throws Exception {
        var session = signIn();

        var page = send(request("/account").header("Cookie", session));

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(sessionCookies(page)).singleElement().asString()
                .startsWith(session + ";").contains(THIRTY_DAYS, "HttpOnly", "Secure", "SameSite=Lax");
    }

    @Test
    void signingOutStillRemovesTheCookie() throws Exception {
        var session = signIn();
        var csrf = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"")
                .matcher(send(request("/account").header("Cookie", session)).body());
        assertThat(csrf.find()).isTrue();

        var signedOut = send(request("/logout").header("Cookie", session)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("_csrf=" + csrf.group(1))));

        // the browser keeps what the last header says
        assertThat(sessionCookies(signedOut)).isNotEmpty().last().asString().contains("Max-Age=0");
    }

    @Test
    void aCookieOfNoSessionIsNotSentAgain() throws Exception {
        var page = send(request("/").header("Cookie", "SESSION=bm8tc3VjaC1zZXNzaW9u"));

        assertThat(sessionCookies(page)).noneMatch(cookie -> cookie.contains("bm8tc3VjaC1zZXNzaW9u"));
    }

    private String signIn() throws IOException, InterruptedException {
        var signedIn = send(request("/test-sign-in?sub=" + newSub()));
        return sessionCookies(signedIn).getLast().split(";")[0];
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static List<String> sessionCookies(HttpResponse<String> response) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(cookie -> cookie.startsWith("SESSION=")).toList();
    }
}
