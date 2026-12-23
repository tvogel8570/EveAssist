package com.eveassist.characters.internal.linking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.internal.sso.EveSso;
import com.eveassist.characters.internal.sso.FakeEveSso;
import com.eveassist.watch.WatchFixture;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Where the EVE sign-in comes back to when a character's alerts page started it. */
@AutoConfigureMockMvc
@Import(TestCharactersConfig.class)
class LinkReturnIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    FakeEveSso sso;
    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void resetSso() {
        sso.reset();
    }

    private RequestPostProcessor signedInAs(String sub) {
        return oidcLogin().idToken(token -> token.subject(sub)).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    /** The character's EVE id is what EVE signs in, and the fake answers for it. */
    private String signInAndReturn(String then) throws Exception {
        var sub = newSub();
        var eveId = WatchFixture.eveId();
        var character = WatchFixture.character(jdbc, viewerFor(sub), eveId);
        jdbc.sql("INSERT INTO watch_consent (character_id) VALUES (?)").param(character).update();
        // the state lives in a Spring Session, so the cookie goes from the first request to the callback, as in a browser
        var session = mvc.perform(get("/characters/link").param("character", character.toString()).param("then", then)
                .with(signedInAs(sub))).andReturn().getResponse().getCookie("SESSION");
        // EVE grants what was asked, which here includes the alerts' permissions
        sso.nextLink = new EveSso.SsoLink(new EveSso.VerifiedToken(eveId, "Watched Alt", "owner-hash-" + eveId,
                sso.askedScopes, Instant.now().plusSeconds(1200)), "refresh-token");

        var back = mvc.perform(get("/characters/link/callback").param("code", "c").param("state", sso.askedState)
                .with(signedInAs(sub)).cookie(session)).andReturn().getResponse().getRedirectedUrl();
        return back.replace(character.toString(), "ID");
    }

    @Test
    void comesBackToTheAlertsPageThatStartedIt() throws Exception {
        assertThat(signInAndReturn("alerts")).isEqualTo("/characters/ID/alerts?linked");
    }

    @Test
    void takesNoAddressFromTheRequest() throws Exception {
        assertThat(signInAndReturn("https://elsewhere.example.org")).startsWith("/characters?linking=");
    }
}
