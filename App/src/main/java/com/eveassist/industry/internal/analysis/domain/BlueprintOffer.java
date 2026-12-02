package com.eveassist.industry.internal.analysis.domain;

import java.math.BigDecimal;
import java.time.Instant;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * How the blueprint of an item can be had: of a level one item, or of a Tech II one that cannot be invented.
 *
 * @param costPerRun what is counted for it: a contract's price per run, otherwise 0
 * @param pricedAt when an {@link Source#EARLIER_CONTRACT} price was found, otherwise null
 */
@ValueObject
public record BlueprintOffer(Source source, BigDecimal costPerRun, Instant pricedAt) {

    public enum Source {
        /** Sold by NPCs, or a kind the rule does not look at. Its cost is not counted. */
        MARKET,
        /** No NPC sells it, and public contracts offer copies. */
        CONTRACT,
        /**
         * Had only from contracts, which offer none now, so it is charged at the last price they gave (the Polarized
         * weapons, the developer, 2026-12-02).
         */
        EARLIER_CONTRACT,
        /**
         * Had only from contracts, which offer none now and never gave a price. Unlike {@link #UNOBTAINABLE}, copies keep coming, so the item is
         * not taken to be out of reach: its cost is not known (the Polarized weapons, the developer, 2026-12-02).
         */
        NO_CONTRACT_PRICE,
        /** Neither, so it is taken that it cannot be bought. */
        UNOBTAINABLE
    }

    public static final BlueprintOffer MARKET = new BlueprintOffer(Source.MARKET, BigDecimal.ZERO, null);
    public static final BlueprintOffer NO_CONTRACT_PRICE = new BlueprintOffer(Source.NO_CONTRACT_PRICE, BigDecimal.ZERO, null);
    public static final BlueprintOffer UNOBTAINABLE = new BlueprintOffer(Source.UNOBTAINABLE, BigDecimal.ZERO, null);

    public BlueprintOffer {
        if ((source == Source.EARLIER_CONTRACT) != (pricedAt != null)) {
            throw new IllegalArgumentException("Only an earlier contract price has a time it was found");
        }
    }

    public static BlueprintOffer contract(BigDecimal costPerRun) {
        return new BlueprintOffer(Source.CONTRACT, costPerRun, null);
    }

    public static BlueprintOffer earlierContract(BigDecimal costPerRun, Instant pricedAt) {
        return new BlueprintOffer(Source.EARLIER_CONTRACT, costPerRun, pricedAt);
    }

    /** Whether what the blueprint costs is known, so that a part made from it can be built. */
    public boolean costKnown() {
        return source == Source.MARKET || source == Source.CONTRACT || source == Source.EARLIER_CONTRACT;
    }

    /** Whether it is a copy from contracts, priced or not, which is costed at ME 0 / TE 0. */
    public boolean fromContracts() {
        return source == Source.CONTRACT || source == Source.EARLIER_CONTRACT || source == Source.NO_CONTRACT_PRICE;
    }
}
