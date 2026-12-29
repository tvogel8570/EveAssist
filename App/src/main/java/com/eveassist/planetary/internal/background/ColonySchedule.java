package com.eveassist.planetary.internal.background;

import com.eveassist.planetary.internal.application.ColonyReadAsked;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Looks for due characters every few minutes; each is read about once an hour. Switched off with
 * {@code eveassist.planetary.background=false}, as tests do.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "eveassist.planetary.background", havingValue = "true", matchIfMissing = true)
class ColonySchedule {

    private final ColonyPoller poller;

    ColonySchedule(ColonyPoller poller) {
        this.poller = poller;
    }

    @Scheduled(initialDelayString = "${eveassist.planetary.initial-delay:PT2M}",
            fixedDelayString = "${eveassist.planetary.check-every:PT5M}")
    void run() {
        Thread.ofVirtual().name("colony-poller").start(poller::pollDue);
    }

    /** A user asked for a read now. A run already going leaves it for the next look. */
    @EventListener
    void on(ColonyReadAsked asked) {
        run();
    }
}
