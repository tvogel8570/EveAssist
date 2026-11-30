package com.eveassist.industry.internal.analysis.domain;

import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Which items of a stored result are listed. Changing them lists differently and needs no new run. An item whose history
 * has not been collected yet is not hidden by the two volume filters.
 *
 * @param minDaysTraded the fewest of the window's days with a trade
 * @param minIskPerDay the least ISK traded a day
 * @param showUnobtainable whether items whose blueprint cannot be bought are listed
 * @param includeNoMargin whether items without a margin are listed
 */
@ValueObject
public record ResultFilters(int minDaysTraded, BigDecimal minIskPerDay, boolean showUnobtainable, boolean includeNoMargin) {

    /** The defaults came from measuring real market data (agreed with the developer, 2026-11-26). */
    public static final ResultFilters DEFAULTS = new ResultFilters(10, new BigDecimal("10000000"), false, true);

    public static final int MOST_DAYS = 15;

    public ResultFilters {
        if (minDaysTraded < 0 || minDaysTraded > MOST_DAYS) {
            throw new IllegalArgumentException("The days traded are from 0 to " + MOST_DAYS);
        }
        if (minIskPerDay == null || minIskPerDay.signum() < 0) {
            throw new IllegalArgumentException("The ISK a day is 0 or more");
        }
    }
}
