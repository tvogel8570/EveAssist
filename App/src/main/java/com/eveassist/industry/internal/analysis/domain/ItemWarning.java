package com.eveassist.industry.internal.analysis.domain;

import com.eveassist.sde.TypeId;
import org.jmolecules.ddd.annotation.ValueObject;

/** Something to say about an item's figures. The type is what it is about. */
@ValueObject
public record ItemWarning(Kind kind, TypeId type) {

    /** What a warning means for the item's figures, worst first (the developer, 2026-12-03). */
    public enum Category {
        /** The item has no cost or no margin, or its blueprint cannot be had: its margin does not count. */
        NO_FIGURE,
        /** The figure is an estimate, or leaves something out. */
        ROUGH,
        /** The figure is sound, but the market may not pay the price. */
        MARKET
    }

    public enum Kind {
        /** A bought material has no price, so there is no margin. */
        UNPRICED_MATERIAL,
        /** The item has no price at the selling basis, so there is no margin. */
        NO_SALE_PRICE,
        /** A built part's surplus has no price, so the cost is too high. */
        UNPRICED_SURPLUS,
        /** A material has no adjusted price. The game counts it as 0 in the install cost, as this does. */
        MISSING_ADJUSTED_PRICE,
        /** An item has no volume, so the hauling is too low. */
        MISSING_VOLUME,
        /** The facility has no manufacturing cost index, so the item has no cost. */
        MISSING_COST_INDEX,
        /** None of the facility's services builds it, so the item has no cost. */
        NOT_OFFERED,
        /** No facility is chosen, so no install cost is counted and the cost is too low. */
        NO_FACILITY,
        /** The blueprint is priced from public contracts, which ask and are not paid, so the figures are rough. */
        CONTRACT_BLUEPRINT,
        /** None offers the blueprint now, so it is charged at the last price contracts gave. Said with the rough warning. */
        EARLIER_CONTRACT_PRICE,
        /** The blueprint is had only from contracts and none offers it now, so there is no cost or margin. */
        UNPRICED_BLUEPRINT,
        /** The item's blueprint is neither on the market nor on contracts, so no cost for it is counted. */
        UNOBTAINABLE_BLUEPRINT,
        /**
         * The item's blueprint is invented, whose cost rests on the community's chance formula and fees not yet read in the
         * game, so it is an estimate (agreed, until the readings confirm it).
         */
        INVENTION_ESTIMATED,
        /** No research facility is chosen, so copying and invention have no install cost and the cost is too low. */
        NO_RESEARCH_FACILITY,
        /** The research facility has no copying cost index, so the item has no cost. */
        COPYING_MISSING_INDEX,
        /** None of the research facility's services copies, so the item has no cost. */
        COPYING_NOT_OFFERED,
        /** The research facility has no invention cost index, so the item has no cost. */
        INVENTION_MISSING_INDEX,
        /** None of the research facility's services invents, so the item has no cost. */
        INVENTION_NOT_OFFERED,
        /** The price the item is sold at is far above what it has traded at. */
        PRICE_ABOVE_TRADED;

        /**
         * Every kind has a category, and a new kind does not compile until it is given one. No facility or no research
         * facility leaves fees out, so the figure is rough rather than missing.
         */
        public Category category() {
            return switch (this) {
                case UNPRICED_MATERIAL, UNPRICED_BLUEPRINT, NO_SALE_PRICE, UNOBTAINABLE_BLUEPRINT, MISSING_COST_INDEX, NOT_OFFERED,
                     COPYING_MISSING_INDEX, COPYING_NOT_OFFERED, INVENTION_MISSING_INDEX, INVENTION_NOT_OFFERED -> Category.NO_FIGURE;
                case UNPRICED_SURPLUS, MISSING_ADJUSTED_PRICE, MISSING_VOLUME, CONTRACT_BLUEPRINT, EARLIER_CONTRACT_PRICE,
                     INVENTION_ESTIMATED, NO_FACILITY, NO_RESEARCH_FACILITY -> Category.ROUGH;
                case PRICE_ABOVE_TRADED -> Category.MARKET;
            };
        }
    }
}
