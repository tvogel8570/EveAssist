package com.eveassist.market.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Starts {@link HistoryLoader} after start-up and then every 15 minutes. A run with nothing due asks ESI nothing, so this
 * is how the day's new history is found after ESI replaces it, and how a restart or a failure is made good. Each run goes
 * on a virtual thread of its own. Switched off with {@code eveassist.market.history.background=false}, as tests do.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "eveassist.market.history.background", havingValue = "true", matchIfMissing = true)
class HistorySchedule {

    private final HistoryLoader loader;

    HistorySchedule(HistoryLoader loader) {
        this.loader = loader;
    }

    @Scheduled(initialDelayString = "${eveassist.market.history.initial-delay:PT3M}",
            fixedDelayString = "${eveassist.market.history.interval:PT15M}")
    void run() {
        Thread.ofVirtual().name("market-history-loader").start(loader::loadDue);
    }
}
