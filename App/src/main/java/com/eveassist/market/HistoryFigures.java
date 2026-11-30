package com.eveassist.market;

import java.math.BigDecimal;

/**
 * What an item traded over the last days of the stored history. A day with no trade counts as none.
 *
 * @param daysTraded the days of the window with a trade
 * @param unitsPerDay the units traded, averaged over the whole window
 * @param iskPerDay the value traded, worked out from ESI's daily averages, so an estimate
 * @param averagePrice that value over the units, or null when nothing traded
 */
public record HistoryFigures(int daysTraded, BigDecimal unitsPerDay, BigDecimal iskPerDay, BigDecimal averagePrice) {
}
