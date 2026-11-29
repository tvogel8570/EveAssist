package com.eveassist.esi;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What one item traded in a region on one day, as ESI gives it. A day with no trade has none.
 *
 * @param average the day's average price
 * @param volume the units traded
 */
public record MarketHistoryDay(LocalDate day, BigDecimal average, BigDecimal highest, BigDecimal lowest, long volume,
                               long orderCount) {
}
