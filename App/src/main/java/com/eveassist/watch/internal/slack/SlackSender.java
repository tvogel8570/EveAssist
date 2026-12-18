package com.eveassist.watch.internal.slack;

import com.eveassist.watch.internal.DestinationSender;
import com.eveassist.watch.internal.Ping;
import com.eveassist.watch.internal.ServiceType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Posts to Slack with {@code chat.postMessage}. Slack answers 200 with {@code "ok": false} for many failures, so the
 * answer's body says whether a message was taken, not the status.
 */
@Component
class SlackSender implements DestinationSender {

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Answer(boolean ok, String error) {
    }

    private final RestClient http;

    SlackSender(RestClient.Builder http, @Value("${eveassist.watch.slack-url:https://slack.com/api}") String url) {
        this.http = http.clone().baseUrl(url).build();
    }

    @Override
    public ServiceType service() {
        return ServiceType.SLACK;
    }

    @Override
    public String text(String plain) {
        // Slack reads <...> as mentions and links, so a player's name must not contain them
        return plain.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Override
    public String link(String url, String label) {
        return "<" + url + "|" + label + ">";
    }

    @Override
    public String strong(String text) {
        return "*" + text + "*";
    }

    @Override
    public String mention(Ping ping) {
        return switch (ping) {
            case EVERYONE -> "<!channel>";
            case ACTIVE -> "<!here>";
            case NONE -> "";
        };
    }

    @Override
    public SendResult send(String token, String channel, String message) {
        try {
            return http.post().uri("/chat.postMessage")
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("channel", channel, "text", message, "unfurl_links", false))
                    .exchange((request, response) -> {
                        var status = response.getStatusCode().value();
                        if (status != 200) {
                            return SendResult.failed("Slack answered " + status, retryAfter(response.getHeaders()));
                        }
                        var answer = response.bodyTo(Answer.class);
                        return answer != null && answer.ok() ? SendResult.ok()
                                : SendResult.failed("Slack refused: " + (answer == null ? "no answer" : answer.error()),
                                        retryAfter(response.getHeaders()));
                    });
        } catch (RestClientException | IllegalArgumentException e) {
            // IllegalArgumentException: a token with a character no header may carry. Its message would quote the token
            return SendResult.failed(e instanceof RestClientException ? "Slack could not be reached"
                    : "The token cannot be sent", null);
        }
    }

    private static Duration retryAfter(HttpHeaders headers) {
        var value = headers.getFirst(HttpHeaders.RETRY_AFTER);
        try {
            return value == null ? null : Duration.ofSeconds(Long.parseLong(value.strip()));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
