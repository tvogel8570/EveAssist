package com.eveassist.industry.internal.analysis.domain;

import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * What sets a seller's market fees in a station: two skills, and the standings of the seller with the station's owner and
 * its faction. The standings are the unmodified ones, without what social skills add to them.
 *
 * <p>Sales tax is 7.5% less 11% of it for each level of Accounting. The broker fee is 3% less 0.3 points for each level of
 * Broker Relations, 0.03 points for each point of faction standing and 0.02 for each of corporation standing. The skills'
 * figures are the SDE's descriptions of them; the standings' are the community's, which CCP does not publish.
 */
@ValueObject
public record TradingProfile(
        int accounting, int brokerRelations, BigDecimal factionStanding, BigDecimal corporationStanding) {

    /**
     * What an analysis assumes until it can be given a character: both skills at V and no standings (decided with the
     * developer on 2026-11-29).
     */
    public static final TradingProfile ASSUMED = new TradingProfile(5, 5, BigDecimal.ZERO, BigDecimal.ZERO);

    private static final BigDecimal BASE_SALES_TAX = new BigDecimal("7.5");
    private static final BigDecimal TAX_SAVED_PER_LEVEL = new BigDecimal("0.11");
    private static final BigDecimal BASE_BROKER_FEE = new BigDecimal("3");
    private static final BigDecimal BROKER_SAVED_PER_LEVEL = new BigDecimal("0.3");
    private static final BigDecimal BROKER_SAVED_PER_FACTION_POINT = new BigDecimal("0.03");
    private static final BigDecimal BROKER_SAVED_PER_CORPORATION_POINT = new BigDecimal("0.02");

    public TradingProfile {
        if (accounting < 0 || accounting > 5 || brokerRelations < 0 || brokerRelations > 5) {
            throw new IllegalArgumentException("A skill level is from 0 to 5");
        }
        if (!isStanding(factionStanding) || !isStanding(corporationStanding)) {
            throw new IllegalArgumentException("A standing is from -10 to 10");
        }
    }

    private static boolean isStanding(BigDecimal standing) {
        return standing != null && standing.abs().compareTo(BigDecimal.TEN) <= 0;
    }

    public BigDecimal salesTaxPercent() {
        return BASE_SALES_TAX.multiply(
                BigDecimal.ONE.subtract(TAX_SAVED_PER_LEVEL.multiply(BigDecimal.valueOf(accounting))));
    }

    public BigDecimal brokerFeePercent() {
        return BASE_BROKER_FEE
                .subtract(BROKER_SAVED_PER_LEVEL.multiply(BigDecimal.valueOf(brokerRelations)))
                .subtract(BROKER_SAVED_PER_FACTION_POINT.multiply(factionStanding))
                .subtract(BROKER_SAVED_PER_CORPORATION_POINT.multiply(corporationStanding));
    }
}
