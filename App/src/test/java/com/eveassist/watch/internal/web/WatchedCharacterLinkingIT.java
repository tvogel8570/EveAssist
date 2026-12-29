package com.eveassist.watch.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.Feature;
import com.eveassist.characters.internal.linking.TestCharactersConfig;
import com.eveassist.characters.internal.sso.EveSso;
import com.eveassist.characters.internal.sso.FakeEveSso;
import com.eveassist.esi.EsiClient;
import com.eveassist.identity.Viewer;
import com.eveassist.watch.WatchFixture;
import com.eveassist.watch.internal.WatchConsentService;
import java.time.Instant;
import java.util.Set;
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

/**
 * Linking a watched character again with the plain button asks only for the features' scopes, and the new token
 * replaces the old one. The user has to be told that the alerts lost their permission.
 */
@AutoConfigureMockMvc
@Import(TestCharactersConfig.class)
class WatchedCharacterLinkingIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    FakeEveSso sso;
    @Autowired
    WatchConsentService consent;
    @Autowired
    JdbcClient jdbc;

    private String sub;
    private Viewer viewer;
    private UUID character;
    private long eveId;

    @BeforeEach
    void setUp() {
        sso.reset();
        sub = newSub();
        viewer = viewerFor(sub);
        eveId = WatchFixture.eveId();
        character = WatchFixture.character(jdbc, viewer, eveId);
        consent.turnOn(viewer, character);
        jdbc.sql("INSERT INTO account_feature (owner_account_id, feature) VALUES (?, ?)")
                .params(viewer.accountId().value(), Feature.INVENTORY.name()).update();
    }

    private RequestPostProcessor signedIn() {
        return oidcLogin().idToken(token -> token.subject(sub))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    /** Presses the plain link button and comes back from EVE with the watched character and these scopes. */
    private String linkAgainGranting(Set<String> scopes) throws Exception {
        sso.nextLink = new EveSso.SsoLink(new EveSso.VerifiedToken(eveId, "Watched Alt", "hash", scopes,
                Instant.now().plusSeconds(1200)), "new-token");
        var session = mvc.perform(get("/characters/link").with(signedIn())).andReturn()
                .getResponse().getCookie("SESSION");
        return mvc.perform(get("/characters/link/callback").param("code", "c").param("state", sso.askedState)
                .with(signedIn()).cookie(session)).andReturn().getResponse().getRedirectedUrl();
    }

    @Test
    void sayingThatTheAlertsPermissionWasDroppedAndOfferingItAgain() throws Exception {
        var redirect = linkAgainGranting(Feature.INVENTORY.scopes());

        assertThat(redirect).isEqualTo("/characters?linking=PERMISSION_MISSING&character=" + character);
        assertThat(mvc.perform(get(redirect).with(signedIn())).andReturn().getResponse().getContentAsString())
                .contains("id=\"give-missing-permission\"")
                .contains("href=\"/characters/link?character=" + character + "\"");
    }

    @Test
    void sayingNothingExtraWhenTheGrantStillHoldsThem() throws Exception {
        var redirect = linkAgainGranting(Set.of(EsiClient.NOTIFICATIONS_SCOPE, EsiClient.STRUCTURES_SCOPE));

        assertThat(redirect).isEqualTo("/characters?linking=RENEWED");
    }
}
