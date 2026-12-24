package com.eveassist.trading.internal.background;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Looks for due characters every minute. Switched off with {@code eveassist.trading.background=false}, as tests do.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "eveassist.trading.background", havingValue = "true", matchIfMissing = true)
class OrderPollSchedule {

    private final OrderPoller poller;

    OrderPollSchedule(OrderPoller poller) {
        this.poller = poller;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1M")
    void run() {
        Thread.ofVirtual().name("order-poller").start(poller::pollDue);
    }
}
