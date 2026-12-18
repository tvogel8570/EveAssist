package com.eveassist.watch.internal.background;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Looks for due characters every minute; each is read only when ESI's cache time has passed. Switched off with
 * {@code eveassist.watch.background=false}, as tests do.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "eveassist.watch.background", havingValue = "true", matchIfMissing = true)
class PollSchedule {

    private final WatchPoller poller;

    PollSchedule(WatchPoller poller) {
        this.poller = poller;
    }

    @Scheduled(initialDelayString = "${eveassist.watch.initial-delay:PT1M}",
            fixedDelayString = "${eveassist.watch.poll-check:PT1M}")
    void run() {
        Thread.ofVirtual().name("watch-poller").start(poller::pollDue);
    }
}
