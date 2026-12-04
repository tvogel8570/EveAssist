package com.eveassist.market;

import java.math.BigDecimal;

/**
 * An item's prices in the snapshot of the order book. A side with no orders at the hub is null.
 *
 * @param depth what the same load said about the item's sell side, or null for a price stored before it was kept
 */
public record SnapshotQuote(BigDecimal sell, BigDecimal buy, SellDepth depth) {

    /** A quote with no sell depth. */
    public SnapshotQuote(BigDecimal sell, BigDecimal buy) {
        this(sell, buy, null);
    }
}
