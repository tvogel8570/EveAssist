package com.eveassist.watch.internal;

import com.eveassist.identity.Viewer;
import com.eveassist.secrets.SecretCipher;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Sends a test message to one of the viewer's destinations. It pings nobody. It calls the service while the page waits, so
 * it holds no database transaction.
 */
@Service
public class TestMessageService {

    public enum Result { SENT, NOT_FOUND, INVALID_CHANNEL, FAILED }

    /** {@code problem} says why the service did not take it. */
    public record Tested(Result result, String problem) {
    }

    private final DestinationRepository destinations;
    private final SecretCipher cipher;
    private final List<DestinationSender> senders;

    TestMessageService(DestinationRepository destinations, SecretCipher cipher, List<DestinationSender> senders) {
        this.destinations = destinations;
        this.cipher = cipher;
        this.senders = senders;
    }

    public Tested send(Viewer viewer, UUID destinationId, String channel, String about) {
        var destination = destinations.find(viewer.accountId(), destinationId);
        if (destination.isEmpty()) {
            return new Tested(Result.NOT_FOUND, null);
        }
        var to = channel == null ? "" : channel.strip();
        if (!RuleService.validChannel(to)) {
            return new Tested(Result.INVALID_CHANNEL, null);
        }
        var sender = senders.stream().filter(s -> s.service() == destination.get().service()).findFirst().orElseThrow();
        var secret = destinations.secret(viewer.accountId(), destinationId, "token").orElseThrow();
        var token = cipher.decrypt(DestinationService.context(destinationId, "token"), secret);
        var message = sender.strong("EveAssist test message") + "\n"
                + sender.text("Alerts for " + about + " will arrive here. A test pings nobody.");
        var sent = sender.send(token, to, message);
        return sent.sent() ? new Tested(Result.SENT, null) : new Tested(Result.FAILED, sent.problem());
    }
}
