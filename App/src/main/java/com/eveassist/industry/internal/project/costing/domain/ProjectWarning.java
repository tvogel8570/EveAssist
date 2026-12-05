package com.eveassist.industry.internal.project.costing.domain;

import com.eveassist.sde.TypeId;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Something the page should say. Every kind that makes the cost too low or wrong blocks issuing a quote (the developer
 * decided on 2026-11-18 that a frozen quote never hides a gap). A notice only tells, and does not block.
 *
 * @param type the item the warning is about
 */
@ValueObject
public record ProjectWarning(Kind kind, TypeId type) {

    public enum Kind {
        /** A bought item has no price, so the materials are too low. */
        UNPRICED_MATERIAL,
        /** A built item's surplus has no price, so the credit is too low and the cost too high. */
        UNPRICED_SURPLUS,
        /**
         * A job's material has no adjusted price in ESI, and the type is the material. A notice: the game counts it as 0 in the estimated item
         * value as this costing does, so the install cost is right (reading G16, 2026-11-25) and it only tells the user why the material adds nothing.
         */
        MISSING_ADJUSTED_PRICE,
        /**
         * A product has no price at the project's basis, in a market-referenced quote, which is the products' Jita prices, so there is no quote. A margin quote does
         * not use them, so it is not raised there. The type is the product, and the way out is a price the user types for it (decided with the developer on
         * 2026-11-25), or the margin quote. It blocks the quote, like any other gap.
         */
        NO_MARKET_PRICE,
        /** An item has no volume while hauling is charged, so the hauling is too low. */
        MISSING_VOLUME,
        /** The jobs' runs make fewer units than the project needs. */
        TOO_FEW_RUNS,
        /** An item is built where no facility has been chosen, so its install cost is left out and the cost is too low. */
        NO_FACILITY,
        /**
         * An item's facility has no manufacturing cost index, so its install cost is left out and the cost is too low. A gap,
         * as the requirements ask of a missing index: it is not taken as 0.
         */
        MISSING_COST_INDEX,
        /** None of the item's facility's services builds it, so it cannot be built there as costed. */
        NOT_OFFERED,
        /** A job uses a blueprint original, which is always available and so is easy to use without meaning to. A notice. */
        USES_ORIGINAL,
        /** One run already takes longer than the time bound, so a job is over it. A notice: the bound cannot be met. */
        TIME_BOUND_NOT_MET,
        /**
         * The item is built from invented copies, whose cost is an expectation from formulas not yet confirmed in the game. It blocks
         * the quote until the readings confirm them (the developer, P3, 2026-12-05).
         */
        INVENTION_ESTIMATED,
        /** The item is invented with no research facility chosen, so the copying and invention fees are left out. */
        NO_RESEARCH_FACILITY,
        /** The research facility has no copying cost index, so the copying fee is left out. */
        COPYING_MISSING_INDEX,
        /** The research facility has no invention cost index, so the invention fee is left out. */
        INVENTION_MISSING_INDEX,
        /** None of the research facility's services copies, so the copy cannot be made there as costed. */
        COPYING_NOT_OFFERED,
        /** None of the research facility's services invents, so the item cannot be invented there as costed. */
        INVENTION_NOT_OFFERED,
        /**
         * No copy of the item's Tech I blueprint can be had: NPCs do not sell the original and the project has no contract price for a
         * copy. The item is costed at its typed blueprint instead, which is not how it can be made.
         */
        UNOBTAINABLE_BLUEPRINT,
        /** The Tech I copy an attempt uses is priced from public contracts, per run. A notice. */
        CONTRACT_BLUEPRINT;

        public boolean blocksQuote() {
            return this != USES_ORIGINAL && this != TIME_BOUND_NOT_MET && this != MISSING_ADJUSTED_PRICE && this != CONTRACT_BLUEPRINT;
        }
    }
}
