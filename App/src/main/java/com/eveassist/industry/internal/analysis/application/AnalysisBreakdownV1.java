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
 * @param invented the invented copies the item is built from, the item's own first; empty for one that has none and for
 *        documents stored before (2026-12-03)
 */
public record AnalysisBreakdownV1(
        List<Line> lines, List<Bought> bought, List<Built> built, BigDecimal salePrice, BigDecimal feePercent,
        BigDecimal flatFee, List<Invented> invented) {

    public AnalysisBreakdownV1 {
        invented = invented == null ? List.of() : List.copyOf(invented);
    }

    public static final int VERSION = 1;

    public record Line(String component, BigDecimal amount) {
    }

    public record Bought(int typeId, String name, long quantity, BigDecimal unitPrice, BigDecimal cost) {
    }

    /**
     * An invented copy: the cheapest of its decryptor options. Amounts are those of one attempt but for the cost per run.
     *
     * @param typeId the item built from it
     * @param sourceTypeId the Tech I product whose blueprint's copy an attempt uses
     * @param decryptorTypeId the decryptor used, null for none
     * @param chance the chance of success, 0.3792 for 37.92%
     * @param runs the runs a success makes
     * @param attempts the attempts expected for the item's runs, not rounded
     * @param techOneCopy one run of the Tech I copy: the copying fee, or its contract price when bought
     * @param copyingFee the fee of copying one run, null when the copy is bought
     * @param secondsPerAttempt copying one run and inventing
     */
    public record Invented(int typeId, String name, int sourceTypeId, String sourceName, Integer decryptorTypeId, String decryptorName,
                           BigDecimal chance, int runs, int me, int te, BigDecimal attempts, BigDecimal datacores,
                           BigDecimal decryptor, BigDecimal techOneCopy, boolean techOneCopyBought, BigDecimal copyingFee,
                           BigDecimal inventionFee, BigDecimal costPerRun, long secondsPerAttempt) {

        /** The expected time to invent the copies for the item's runs: the attempts times one, to the second. */
        public long expectedSeconds() {
            return attempts.multiply(BigDecimal.valueOf(secondsPerAttempt)).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact();
        }
    }

    /** @param earlierPriceFrom when its blueprint is charged at an earlier contract price, when that was found */
    public record Built(int typeId, String name, long unitsNeeded, long unitsMade, long runs, int me, int te,
                        java.time.Instant earlierPriceFrom) {
    }
}
