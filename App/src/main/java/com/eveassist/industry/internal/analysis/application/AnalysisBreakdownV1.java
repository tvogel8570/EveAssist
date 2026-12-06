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
 * @param market what the market said of the sale price when the analysis ran; null for documents stored before (2026-12-04)
 */
public record AnalysisBreakdownV1(
        List<Line> lines, List<Bought> bought, List<Built> built, BigDecimal salePrice, BigDecimal feePercent,
        BigDecimal flatFee, List<Invented> invented, Market market) {

    public AnalysisBreakdownV1 {
        invented = invented == null ? List.of() : List.copyOf(invented);
    }

    /** With no market figures. */
    public AnalysisBreakdownV1(
            List<Line> lines, List<Bought> bought, List<Built> built, BigDecimal salePrice, BigDecimal feePercent,
            BigDecimal flatFee, List<Invented> invented) {
        this(lines, bought, built, salePrice, feePercent, flatFee, invented, null);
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

    /**
     * @param earlierPriceFrom when its blueprint is charged at an earlier contract price, when that was found
     * @param blueprintCostPerRun what a run was charged for the blueprint, as its jobs were costed (a bought copy's price per run, or
     *        0); null for documents stored before 2026-12-06, which a project started from the item then cannot take it from
     */
    public record Built(int typeId, String name, long unitsNeeded, long unitsMade, long runs, int me, int te,
                        java.time.Instant earlierPriceFrom, BigDecimal blueprintCostPerRun) {

        /** Without the blueprint cost, as before 2026-12-06. */
        public Built(int typeId, String name, long unitsNeeded, long unitsMade, long runs, int me, int te,
                     java.time.Instant earlierPriceFrom) {
            this(typeId, name, unitsNeeded, unitsMade, runs, me, te, earlierPriceFrom, null);
        }
    }

    /**
     * What the order book and the history said of the item's sale price when the analysis ran: the Jita sell side, the
     * rest of The Forge, and what it traded at (layout B of documentation/mockups/analysis-sell-depth.html, the developer,
     * 2026-12-04). Any figure the market data lacked is null. Margins are those the item would have if sold at that price,
     * with the same cost and fees.
     *
     * @param pricesAsOf when the order book the prices come from was read, which the age of the sell price is measured from
     * @param hubSellOrders the sell orders at Jita 4-4
     * @param sellPriceSetAt the newest time of issue among the sell orders the sale price is worked out from
     * @param outsideLowestSell the cheapest sell order elsewhere in The Forge
     * @param outsideUnitsBelowSell the units for sale elsewhere in The Forge below Jita's sell price
     * @param tradedAverage the average price the item traded at in The Forge over the history's window
     * @param unitsPerDay the units it traded a day over that window
     * @param costPerUnit the item's cost per unit, which the margins are worked out from
     * @param marginAtSale the margin at the sale price, as the result has it
     * @param marginAtOutsideLowest the margin if sold at the cheapest sell order elsewhere
     * @param marginAtTradedAverage the margin if sold at the traded average
     */
    public record Market(java.time.Instant pricesAsOf, Integer hubSellOrders, java.time.Instant sellPriceSetAt, BigDecimal outsideLowestSell,
                         Long outsideUnitsBelowSell, BigDecimal tradedAverage, BigDecimal unitsPerDay, BigDecimal costPerUnit,
                         BigDecimal marginAtSale, BigDecimal marginAtOutsideLowest, BigDecimal marginAtTradedAverage) {
    }
}
