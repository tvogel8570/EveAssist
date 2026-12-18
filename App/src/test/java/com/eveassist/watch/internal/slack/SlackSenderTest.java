package com.eveassist.watch.internal.slack;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class SlackSenderTest {

    private MockRestServiceServer slack;
    private SlackSender sender;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        slack = MockRestServiceServer.bindTo(builder).build();
        sender = new SlackSender(builder, "https://slack.test/api");
    }

    @Test
    void postsTheMessageAsJsonWithTheTokenInTheHeader() {
        slack.expect(requestTo("https://slack.test/api/chat.postMessage"))
                .andExpect(header("Authorization", "Bearer xoxb-test"))
                .andExpect(content().json("{\"channel\":\"#alerts\",\"text\":\"hello\"}"))
                .andRespond(withSuccess("{\"ok\":true}", MediaType.APPLICATION_JSON));

        assertThat(sender.send("xoxb-test", "#alerts", "hello").sent()).isTrue();
        slack.verify();
    }

    @Test
    void aRefusalInA200IsAFailure() {
        slack.expect(requestTo("https://slack.test/api/chat.postMessage")).andRespond(
                withSuccess("{\"ok\":false,\"error\":\"not_in_channel\"}", MediaType.APPLICATION_JSON));

        var result = sender.send("xoxb-test", "#alerts", "hello");

        assertThat(result.sent()).isFalse();
        assertThat(result.problem()).contains("not_in_channel").doesNotContain("xoxb");
    }

    @Test
    void aRateLimitSaysHowLongToWait() {
        slack.expect(requestTo("https://slack.test/api/chat.postMessage"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "30"));

        assertThat(sender.send("xoxb-test", "#alerts", "hello").retryAfter()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void aPlayersNameCannotPingTheChannelOrMakeALink() {
        assertThat(sender.text("<!channel> <https://evil|x> & co"))
                .isEqualTo("&lt;!channel&gt; &lt;https://evil|x&gt; &amp; co");
    }
}
