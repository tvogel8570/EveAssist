package com.eveassist.market.internal;

import java.math.BigDecimal;

/** One item's prices at a trade hub. A side with no orders is null, and both are never null. */
public record SnapshotPrice(BigDecimal sell, BigDecimal buy) {
}
