package com.eveassist.watch.internal.background;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Looks for waiting alerts. Switched off with {@code eveassist.watch.background=false}, as tests do. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "eveassist.watch.background", havingValue = "true", matchIfMissing = true)
class SendSchedule {

    private final WatchSender sender;

    SendSchedule(WatchSender sender) {
        this.sender = sender;
    }

    @Scheduled(initialDelayString = "${eveassist.watch.initial-delay:PT1M}",
            fixedDelayString = "${eveassist.watch.send-check:PT15S}")
    void run() {
        Thread.ofVirtual().name("watch-sender").start(sender::sendDue);
    }
}
