package com.eveassist.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.eveassist.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class SignInIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @LocalServerPort
    int port;

    @Test
    void homePageIsPublicAndOffersSignIn() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("id=\"sign-in\"")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("??"))));
    }

    @Test
    void homePageGuidesANewVisitor() throws Exception {
        var page = mvc.perform(get("/")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(page).contains("id=\"hero-sign-in\"", "id=\"first-steps\"", "id=\"faq\"");
        for (var n = 1; n <= 6; n++) {
            assertThat(page).contains("id=\"step-" + n + "\"");
        }
        // the questions are sections that open and close like the others, one for each group, and the groups include each item of the top menu
        for (var group : new String[] {"start", "safety", "plans", "projects", "analysis", "facilities", "bpc", "inventory", "blueprints", "characters"}) {
            assertThat(page).contains("id=\"faq-" + group + "\"", "data-section=\"home-faq-" + group + "\"");
        }
        // Permissions and privacy points to the source on GitHub
        assertThat(page).contains("href=\"https://github.com/tvogel8570/EveAssist\"");
        assertThat(page).contains("What is EveAssist?", "Can EveAssist change anything in the game?",
                "What are item types, stacks and units?", "What is a plan?");
        assertThat(page).contains("href=\"/characters\"");
        assertThat(page).doesNotContain("??");
    }

    @Test
    void homePageForASignedInUserHasNoSignInButton() throws Exception {
        var sub = UUID.randomUUID().toString();
        accounts.signedIn(sub, "Returning Player");

        mvc.perform(get("/").with(oidcLogin()
                        .idToken(token -> token.subject(sub))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.not(Matchers.containsString("id=\"hero-sign-in\""))))
                .andExpect(content().string(Matchers.containsString("id=\"first-steps\"")));
    }

    @Test
    void otherPagesSendAVisitorToSignIn() throws Exception {
        mvc.perform(get("/account"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/oauth2/authorization/keycloak"));
    }

    @Test
    void accountPageShowsTheAccount() throws Exception {
        var sub = UUID.randomUUID().toString();
        var account = accounts.signedIn(sub, "Where Am I");

        mvc.perform(get("/account").with(oidcLogin()
                        .idToken(token -> token.subject(sub))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("Where Am I")))
                .andExpect(content().string(Matchers.containsString(account.id().value().toString())))
                .andExpect(content().string(Matchers.containsString("ROLE_USER")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("??"))));
    }

    @Test
    void repeatedSignInKeepsTheAccountAndItsName() {
        var sub = UUID.randomUUID().toString();
        var first = accounts.signedIn(sub, "First Name");
        var second = accounts.signedIn(sub, "Changed At Provider");

        assertThat(second).isEqualTo(first);
    }

    @Test
    void differentKeycloakUsersWithTheSameNameGetDifferentAccounts() {
        var one = accounts.signedIn(UUID.randomUUID().toString(), "Same Name");
        var other = accounts.signedIn(UUID.randomUUID().toString(), "Same Name");

        assertThat(one.id()).isNotEqualTo(other.id());
    }

    @Test
    void apiIsClosedUntilItIsBuilt() throws Exception {
        mvc.perform(get("/api/v1/plans").with(oidcLogin())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/plans")).andExpect(status().isUnauthorized());
    }

    @Test
    void signOutNeedsCsrfTokenAndEndsAtKeycloakOrHome() throws Exception {
        mvc.perform(post("/logout").with(oidcLogin())).andExpect(status().isForbidden());
        mvc.perform(post("/logout").with(oidcLogin()).with(csrf())).andExpect(status().isFound());
    }

    @Test
    void sessionCookieIsHttpOnlySecureAndLax() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/oauth2/authorization/keycloak"))
                .GET().build();
        var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding());

        var cookie = response.headers().firstValue("Set-Cookie").orElseThrow();
        assertThat(cookie).startsWith("SESSION=").contains("HttpOnly").contains("Secure").contains("SameSite=Lax");
    }
}
