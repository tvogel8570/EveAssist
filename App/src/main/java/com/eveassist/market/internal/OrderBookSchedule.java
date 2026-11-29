package com.eveassist.market.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Starts {@link OrderBookLoader} after start-up and then every 30 minutes (the developer decided on 2026-11-27). Each run
 * goes on a virtual thread of its own, so the scheduler's single thread stays free. Switched off with
 * {@code eveassist.market.orders.background=false}, as tests do.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "eveassist.market.orders.background", havingValue = "true", matchIfMissing = true)
class OrderBookSchedule {

    private final OrderBookLoader loader;

    OrderBookSchedule(OrderBookLoader loader) {
        this.loader = loader;
    }

    @Scheduled(initialDelayString = "${eveassist.market.orders.initial-delay:PT2M}",
            fixedDelayString = "${eveassist.market.orders.interval:PT30M}")
    void run() {
        Thread.ofVirtual().name("order-book-loader").start(loader::load);
    }
}
