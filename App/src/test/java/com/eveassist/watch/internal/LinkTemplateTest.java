package com.eveassist.watch.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LinkTemplateTest {

    @Test
    void anHttpsAddressWithKnownPlaceholdersIsAccepted() {
        assertThat(new LinkTemplate("Map", "https://example.com/map?system={systemName}").valid()).isTrue();
        assertThat(new LinkTemplate("zKb", "https://zkillboard.com/character/{characterId}/").valid()).isTrue();
    }

    @Test
    void refusesWhatCouldBreakOrDisguiseALink() {
        assertThat(new LinkTemplate("x", "http://example.com/").valid()).isFalse();
        assertThat(new LinkTemplate("x", "https://example.com/{secret}").valid()).isFalse();
        assertThat(new LinkTemplate("x", "https://example.com/|<!channel>").valid()).isFalse();
        assertThat(new LinkTemplate("<!channel>", "https://example.com/").valid()).isFalse();
        assertThat(new LinkTemplate(" ", "https://example.com/").valid()).isFalse();
        assertThat(new LinkTemplate("x", "javascript:alert(1)").valid()).isFalse();
    }
}
