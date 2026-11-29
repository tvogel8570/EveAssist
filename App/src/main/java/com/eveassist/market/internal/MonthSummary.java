package com.eveassist.market.internal;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What an item traded in one month: the totals of its days, with the average price weighted by volume. */
public record MonthSummary(LocalDate month, long volume, int daysTraded, BigDecimal average, BigDecimal highest,
                           BigDecimal lowest, long orderCount) {
}
