package com.eveassist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

/** Every kind of data the page that asks before deleting an account counts has a name, whichever module it comes from. */
@AutoConfigureMockMvc
class AccountDeletionLabelsIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void everyCountedKindOfDataHasAName() throws Exception {
        var sub = newSub();
        accounts.signedIn(sub, "Test Pilot");

        var page = mvc.perform(get("/account/delete").with(oidcLogin().idToken(token -> token.subject(sub))
                .authorities(new SimpleGrantedAuthority("ROLE_USER")))).andReturn().getResponse().getContentAsString();

        assertThat(page).contains("deletion-counts").doesNotContain("??");
        assertThat(page).contains("0 facilities", "0 projects", "0 quotes");
    }
}
