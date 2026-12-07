package com.eveassist.industry.internal.facility.domain;

import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * What the user types for a facility besides its indices and taxes, in whole percents: the structure's bonuses, which are
 * used only where the SDE does not give them (another Upwell structure, a structure not said, or a facility kept typed by
 * the migration), the manufacturing rig bonuses of a facility that lists no rigs, and the SCC surcharge.
 */
@ValueObject
public record TypedValues(
        BigDecimal structureMaterialPercent, BigDecimal rigMaterialPercent, BigDecimal structureTimePercent,
        BigDecimal rigTimePercent, BigDecimal structureCostPercent, BigDecimal sccSurchargePercent) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public TypedValues {
        for (var percent : new BigDecimal[] {structureMaterialPercent, rigMaterialPercent, structureTimePercent, rigTimePercent,
                structureCostPercent, sccSurchargePercent}) {
            if (percent == null || percent.signum() < 0 || percent.compareTo(HUNDRED) > 0) {
                throw new IllegalArgumentException("A facility percentage must be from 0 to 100, was " + percent);
            }
        }
    }
}
