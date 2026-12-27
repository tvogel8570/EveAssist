package com.eveassist.planetary.internal.domain;

import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/** What selling and exporting cost, in percent. */
@ValueObject
public record PlanetaryFees(BigDecimal salesTaxPercent, BigDecimal brokerFeePercent, BigDecimal customsTaxPercent) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Sales tax with Accounting V, broker fee with Broker Relations V and no standings, and a low customs tax. */
    public static final PlanetaryFees DEFAULT =
            new PlanetaryFees(new BigDecimal("3.375"), new BigDecimal("1.5"), new BigDecimal("5"));

    public PlanetaryFees {
        if (!isPercent(salesTaxPercent) || !isPercent(brokerFeePercent) || !isPercent(customsTaxPercent)
                || salesTaxPercent.add(brokerFeePercent).compareTo(HUNDRED) > 0) {
            throw new IllegalArgumentException("A fee is from 0 to 100 percent, and the market's two no more than 100");
        }
    }

    private static boolean isPercent(BigDecimal value) {
        return value != null && value.signum() >= 0 && value.compareTo(HUNDRED) <= 0;
    }
}
