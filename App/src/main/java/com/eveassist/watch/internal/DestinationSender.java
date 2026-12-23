package com.eveassist.watch.internal;

import java.time.Duration;

/**
 * Sends alerts through one kind of service, and says how that service writes a message. There is one for each
 * {@link ServiceType}; only Slack is built.
 */
public interface DestinationSender {

    /** Sent, or not, with why and how long the service asked to wait ({@code retryAfter} may be null). */
    record SendResult(boolean sent, String problem, Duration retryAfter) {

        public static SendResult ok() {
            return new SendResult(true, null, null);
        }

        public static SendResult failed(String problem, Duration retryAfter) {
            return new SendResult(false, problem, retryAfter);
        }
    }

    ServiceType service();

    /** Text from EVE or a player, made safe to put into a message. */
    String text(String plain);

    /** A link with a label; both have been checked or escaped. */
    String link(String url, String label);

    /** Text that stands out, for a field's name. */
    String strong(String text);

    /** How the service calls people, or an empty string for nobody. */
    String mention(Ping ping);

    /** Never throws, and never puts the token in a problem. */
    SendResult send(String token, String channel, String message);
}
