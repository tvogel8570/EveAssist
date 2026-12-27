package com.eveassist.planetary.internal.domain;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * What selling a product leaves for each P1 unit that went into it, which compares products of different tiers on the
 * extraction they use.
 */
public final class NetValue {

    /** A customs office taxes an export at the full value and an import at half of it. */
    private static final BigDecimal EXPORT_AND_IMPORT = new BigDecimal("1.5");

    private NetValue() {
    }

    /**
     * @param price the sale price of one item
     * @param customsValue what a customs office counts one item as worth
     * @param p1Units the P1 units in one item
     * @param p1CustomsValue what a customs office counts one P1 unit as worth
     * @param throughFactory true when the P1 is hauled to another planet, so it is exported and imported first
     */
    public static BigDecimal perP1(BigDecimal price, BigDecimal customsValue, BigDecimal p1Units,
            BigDecimal p1CustomsValue, boolean throughFactory, PlanetaryFees fees) {
        var marketShare = BigDecimal.ONE.subtract(
                fees.salesTaxPercent().add(fees.brokerFeePercent()).movePointLeft(2));
        var customsRate = fees.customsTaxPercent().movePointLeft(2);
        var left = price.multiply(marketShare).subtract(customsRate.multiply(customsValue));
        if (throughFactory) {
            left = left.subtract(p1Units.multiply(customsRate).multiply(p1CustomsValue).multiply(EXPORT_AND_IMPORT));
        }
        return left.divide(p1Units, MathContext.DECIMAL64);
    }
}
