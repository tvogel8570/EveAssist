package com.eveassist.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.web.http.CookieSerializer;

/** A signed-in user stays signed in until they sign out, or 30 days pass without a request (see identity-and-tokens.md). */
class SessionLifetimeIT extends IntegrationTest {

    @Autowired
    FindByIndexNameSessionRepository<?> sessions;

    @Autowired
    CookieSerializer cookies;

    @Test
    void aSessionExpiresAfterThirtyDaysWithoutARequest() {
        assertThat(sessions.createSession().getMaxInactiveInterval()).isEqualTo(Duration.ofDays(30));
    }

    @Test
    void theSessionCookieOutlivesTheBrowser() {
        var response = new MockHttpServletResponse();
        cookies.writeCookieValue(new CookieSerializer.CookieValue(new MockHttpServletRequest(), response, "an-id"));

        var cookie = response.getHeader("Set-Cookie");
        assertThat(cookie).contains("Max-Age=" + Duration.ofDays(30).toSeconds()).contains("HttpOnly").contains("SameSite=Lax");
    }
}
