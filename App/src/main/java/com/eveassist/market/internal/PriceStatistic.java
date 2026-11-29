package com.eveassist.market.internal;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One side of an item's prices over a day or a month.
 *
 * @param from the day, or the first of the month
 * @param days the days summed up: 1 for a day
 * @param loads the loads of the order book in that time
 * @param samples those that gave this side a price
 * @param median of a day's samples; for a month the median of its days' medians
 */
public record PriceStatistic(LocalDate from, boolean buy, int days, int loads, int samples, BigDecimal mean,
                             BigDecimal stdDev, BigDecimal median, BigDecimal highest, BigDecimal lowest) {
}
