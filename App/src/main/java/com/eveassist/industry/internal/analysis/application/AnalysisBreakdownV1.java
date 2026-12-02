package com.eveassist.industry.internal.analysis.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * Why an item's figures are what they are, stored as a document with the result and only ever shown. It also holds the
 * prices used, which a project started from the item copies. Amounts are for all the runs unless they say per unit.
 * A change that alters what a field means, or removes one, needs a new version of this record.
 *
 * @param lines each step of the cost
 * @param bought what is bought, with the unit price used, null for an item with none
 * @param built what is built, the item itself first
 * @param feePercent what the fees take of the sale price
 * @param flatFee the fee paid once for the batch
 */
public record AnalysisBreakdownV1(
        List<Line> lines, List<Bought> bought, List<Built> built, BigDecimal salePrice, BigDecimal feePercent,
        BigDecimal flatFee) {

    public static final int VERSION = 1;

    public record Line(String component, BigDecimal amount) {
    }

    public record Bought(int typeId, String name, long quantity, BigDecimal unitPrice, BigDecimal cost) {
    }

    /** @param earlierPriceFrom when its blueprint is charged at an earlier contract price, when that was found */
    public record Built(int typeId, String name, long unitsNeeded, long unitsMade, long runs, int me, int te,
                        java.time.Instant earlierPriceFrom) {
    }
}
