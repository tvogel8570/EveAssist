package com.eveassist.market;

import java.math.BigDecimal;

/** An item's prices in the snapshot of the order book. A side with no orders at the hub is null. */
public record SnapshotQuote(BigDecimal sell, BigDecimal buy) {
}
