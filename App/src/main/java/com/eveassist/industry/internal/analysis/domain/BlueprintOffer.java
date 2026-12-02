package com.eveassist.industry.internal.analysis.domain;

import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * How the blueprint of an item can be had: of a level one item, or of a Tech II one that cannot be invented.
 *
 * @param costPerRun what is counted for it: a contract's price per run, otherwise 0
 */
@ValueObject
public record BlueprintOffer(Source source, BigDecimal costPerRun) {

    public enum Source {
        /** Sold by NPCs, or a kind the rule does not look at. Its cost is not counted. */
        MARKET,
        /** No NPC sells it, and public contracts offer copies. */
        CONTRACT,
        /**
         * Had only from contracts, which offer none now. Unlike {@link #UNOBTAINABLE}, copies keep coming, so the item is
         * not taken to be out of reach: its cost is not known (the Polarized weapons, the developer, 2026-12-02).
         */
        NO_CONTRACT_PRICE,
        /** Neither, so it is taken that it cannot be bought. */
        UNOBTAINABLE
    }

    public static final BlueprintOffer MARKET = new BlueprintOffer(Source.MARKET, BigDecimal.ZERO);
    public static final BlueprintOffer NO_CONTRACT_PRICE = new BlueprintOffer(Source.NO_CONTRACT_PRICE, BigDecimal.ZERO);
    public static final BlueprintOffer UNOBTAINABLE = new BlueprintOffer(Source.UNOBTAINABLE, BigDecimal.ZERO);

    public static BlueprintOffer contract(BigDecimal costPerRun) {
        return new BlueprintOffer(Source.CONTRACT, costPerRun);
    }

    /** Whether what the blueprint costs is known, so that a part made from it can be built. */
    public boolean costKnown() {
        return source == Source.MARKET || source == Source.CONTRACT;
    }

    /** Whether it is a copy from contracts, priced or not, which is costed at ME 0 / TE 0. */
    public boolean fromContracts() {
        return source == Source.CONTRACT || source == Source.NO_CONTRACT_PRICE;
    }
}
