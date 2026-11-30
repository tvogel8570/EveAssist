package com.eveassist.industry.internal.analysis.domain;

import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * How the blueprint of a level one item can be had.
 *
 * @param costPerRun what is counted for it: a contract's price per run, otherwise 0
 */
@ValueObject
public record BlueprintOffer(Source source, BigDecimal costPerRun) {

    public enum Source {
        /** Sold on the market, or a kind the rule does not look at. Its cost is not counted. */
        MARKET,
        /** Not sold on the market, and offered on public contracts as copies. */
        CONTRACT,
        /** Neither, so it is taken that it cannot be bought. */
        UNOBTAINABLE
    }

    public static final BlueprintOffer MARKET = new BlueprintOffer(Source.MARKET, BigDecimal.ZERO);
    public static final BlueprintOffer UNOBTAINABLE = new BlueprintOffer(Source.UNOBTAINABLE, BigDecimal.ZERO);

    public static BlueprintOffer contract(BigDecimal costPerRun) {
        return new BlueprintOffer(Source.CONTRACT, costPerRun);
    }
}
