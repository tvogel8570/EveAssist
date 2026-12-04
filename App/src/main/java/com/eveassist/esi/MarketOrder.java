package com.eveassist.esi;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One order of a region's market.
 *
 * @param issued when the order was placed or its price last changed, as ESI's {@code issued} gives it; null where a caller made
 *        the order without one
 */
public record MarketOrder(long orderId, int typeId, long locationId, boolean buy, BigDecimal price, long volumeRemain, Instant issued) {

    /** An order with no time of issue. */
    public MarketOrder(long orderId, int typeId, long locationId, boolean buy, BigDecimal price, long volumeRemain) {
        this(orderId, typeId, locationId, buy, price, volumeRemain, null);
    }
}
