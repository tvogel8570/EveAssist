package com.eveassist.esi;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One of a character's own market orders, from its open orders or its order history.
 *
 * @param range       how far a buy order reaches: {@code station}, {@code solarsystem}, {@code region} or a number of jumps
 * @param duration    the days the order is valid, counted from {@code issued}
 * @param corporation true when the order was placed for a corporation
 * @param state       {@code cancelled} or {@code expired} in the history, null for an open order
 */
public record CharacterMarketOrder(long orderId, int typeId, long locationId, int regionId, boolean buy, String range,
        BigDecimal price, long volumeRemain, long volumeTotal, Long minVolume, BigDecimal escrow, int duration,
        Instant issued, boolean corporation, String state) {
}
