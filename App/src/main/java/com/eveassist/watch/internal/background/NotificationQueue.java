package com.eveassist.watch.internal.background;

import com.eveassist.esi.CharacterNotification;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Turns what ESI returned into waiting alerts, all of a character's rules in one transaction. */
@Component
class NotificationQueue {

    /** ESI returns at most this many notifications, the newest. */
    static final int MOST_ESI_RETURNS = 500;

    private static final Logger log = LoggerFactory.getLogger(NotificationQueue.class);

    private final WatchBackgroundRepository watch;

    NotificationQueue(WatchBackgroundRepository watch) {
        this.watch = watch;
    }

    /**
     * For each rule, queues the matching notifications it has not yet seen and remembers the newest one seen. A rule
     * that has seen none yet takes those newer than itself, so that history is not alerted on. Notification ids rise
     * with time.
     */
    @Transactional
    void queue(UUID characterId, List<CharacterNotification> notifications) {
        if (notifications.isEmpty()) {
            return;
        }
        var oldestFirst = notifications.stream()
                .sorted(Comparator.comparingLong(CharacterNotification::notificationId)).toList();
        var oldest = oldestFirst.getFirst();
        var newest = oldestFirst.getLast().notificationId();
        for (var rule : watch.rules(characterId)) {
            var seen = rule.queuedUpTo();
            for (var notification : oldestFirst) {
                var fresh = seen == null ? notification.timestamp().isAfter(rule.createdAt())
                        : notification.notificationId() > seen;
                if (fresh && rule.types().contains(notification.type())) {
                    watch.queue(rule.key(), notification.notificationId(), notification.type(),
                            notification.timestamp(), notification.text());
                }
            }
            // a full list whose oldest entry is already new means that older new ones have dropped out of it
            var missed = notifications.size() >= MOST_ESI_RETURNS && (seen == null
                    ? oldest.timestamp().isAfter(rule.createdAt())
                    : oldest.notificationId() > seen);
            if (missed) {
                log.warn("Attack watch: notifications of character {} were missed; ESI returns only the newest {}",
                        characterId, MOST_ESI_RETURNS);
            }
            watch.advance(rule.key(), seen == null ? newest : Math.max(seen, newest), missed);
        }
    }
}
