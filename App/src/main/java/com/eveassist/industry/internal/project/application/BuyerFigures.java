package com.eveassist.industry.internal.project.application;

import java.math.BigDecimal;

/**
 * What the buyer pays, and what that leaves: the total of the quote's rows, which rounding up each price per unit can put
 * above the price the costing calculated, the price per unit over all units delivered, and the profit and margin on that
 * total.
 */
public record BuyerFigures(BigDecimal price, BigDecimal pricePerUnit, BigDecimal profit, BigDecimal marginPercent) {
}
