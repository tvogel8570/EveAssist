package com.eveassist.esi;

import java.time.Instant;

/**
 * One in-game notification of a character. The {@code type} is kept as ESI's own string: CCP adds types, and a fixed
 * list would fail on the whole answer. The {@code text} is YAML whose fields depend on the type, and may be empty.
 */
public record CharacterNotification(long notificationId, String type, long senderId, Instant timestamp, String text) {
}
