package com.eveassist.industry.internal.analysis.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * What selling costs.
 *
 * @param salesTaxPercent a part of the sale price
 * @param brokerFeePercent another part of the sale price
 * @param flatFee ISK once for each item's batch of runs, as one contract for it would cost
 */
@ValueObject
public record Fees(BigDecimal salesTaxPercent, BigDecimal brokerFeePercent, BigDecimal flatFee) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int SCALE = 6;

    /** Far above any real amount, and well within what the database column holds. */
    private static final BigDecimal MOST = new BigDecimal("1000000000000000");

    public Fees {
        if (salesTaxPercent == null || brokerFeePercent == null || salesTaxPercent.signum() < 0
                || brokerFeePercent.signum() < 0 || salesTaxPercent.add(brokerFeePercent).compareTo(HUNDRED) > 0) {
            throw new IllegalArgumentException("The sales tax and broker fee are 0 or more, and no more than 100 together");
        }
        if (flatFee == null || flatFee.signum() < 0) {
            throw new IllegalArgumentException("The flat fee is 0 or more");
        }
    }

    /** Refuses a fee too large to store, for a value as it is entered. */
    public void requireEnterable() {
        if (flatFee.compareTo(MOST) > 0) {
            throw new IllegalArgumentException("The flat fee is at most " + MOST);
        }
    }

    /** The part of the sale price the fees take, in percent. */
    public BigDecimal percent() {
        return salesTaxPercent.add(brokerFeePercent);
    }

    /** What selling a unit at a price leaves, after these fees and the cost: per unit, and in percent of the price. */
    public record Sale(BigDecimal profitPerUnit, BigDecimal marginPercent) {
    }

    /**
     * What selling a unit at that price leaves. The flat fee is paid once for the batch, so each unit carries its part.
     *
     * @param price a unit's sale price, more than 0
     * @param units the units of the batch
     */
    public Sale sale(BigDecimal price, BigDecimal costPerUnit, long units) {
        var afterFees = price.multiply(HUNDRED.subtract(percent())).movePointLeft(2);
        var flatPerUnit = flatFee.divide(BigDecimal.valueOf(units), SCALE, RoundingMode.HALF_UP);
        var profit = afterFees.subtract(flatPerUnit).subtract(costPerUnit).setScale(SCALE, RoundingMode.HALF_UP);
        return new Sale(profit, profit.multiply(HUNDRED).divide(price, SCALE, RoundingMode.HALF_UP));
    }
}
