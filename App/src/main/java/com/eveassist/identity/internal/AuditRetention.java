package com.eveassist.identity.internal;

import java.time.Clock;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Deletes audit entries older than a year, once a day. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "eveassist.audit.purge", havingValue = "true", matchIfMissing = true)
class AuditRetention {

    private static final Logger log = LoggerFactory.getLogger(AuditRetention.class);

    private final JdbcAuditLog audit;
    private final AtomicBoolean running = new AtomicBoolean();

    AuditRetention(JdbcAuditLog audit) {
        this.audit = audit;
    }

    @Scheduled(initialDelayString = "PT5M", fixedDelayString = "P1D")
    void start() {
        Thread.ofVirtual().name("audit-retention").start(this::purge);
    }

    void purge() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            var cutoff = ZonedDateTime.now(Clock.systemUTC().withZone(ZoneOffset.UTC)).minusYears(1).toInstant();
            var removed = audit.deleteBefore(cutoff);
            if (removed > 0) {
                log.info("Deleted {} audit entries older than a year", removed);
            }
        } finally {
            running.set(false);
        }
    }
}
