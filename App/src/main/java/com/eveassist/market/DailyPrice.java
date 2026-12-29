package com.eveassist.market;

import java.math.BigDecimal;

/**
 * What an item traded on one day of The Forge.
 *
 * @param daysBack the days before the latest day stored for any item, which is 0
 * @param averagePrice ESI's average of the day
 * @param volume the units traded
 */
public record DailyPrice(int daysBack, BigDecimal averagePrice, long volume) {
}
