package com.eveassist.market;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * What one load of the order book says about an item's sell side besides its price at the hub: how many sell orders the hub
 * has, how fresh the orders that set its price are, and what the rest of the region offers. They tell a hub price that only a
 * few asks hold up from one the whole region charges (see documentation/jita-scammer.md). Figures only: an analysis shows them
 * with each item, and no rule judges them.
 *
 * @param hubSellOrders the sell orders at the hub
 * @param sellPriceSetAt the newest time of issue among the sell orders the hub's sell price is worked out from, or null when
 *        the hub has no sell order
 * @param outsideLowestSell the cheapest sell order in the region away from the hub, or null when there is none
 * @param outsideUnitsBelowSell the units for sale in the region away from the hub priced below the hub's sell price, or null
 *        when the hub has no sell price
 */
public record SellDepth(int hubSellOrders, Instant sellPriceSetAt, BigDecimal outsideLowestSell, Long outsideUnitsBelowSell) {
}
