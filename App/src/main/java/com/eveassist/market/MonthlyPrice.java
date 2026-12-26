package com.eveassist.market;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What an item traded in one finished month of The Forge.
 *
 * @param month the month's first day
 * @param averagePrice ESI's daily averages, weighted by each day's volume
 * @param volume the units traded in the month
 */
public record MonthlyPrice(LocalDate month, BigDecimal averagePrice, long volume, int daysTraded) {
}
