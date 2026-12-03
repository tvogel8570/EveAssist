package com.eveassist.sde;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * How secure a solar system is, as far as rigs care: each rig scales its bonus by a factor for the band
 * ({@link SecurityFactors}). Wormhole systems use the null-sec factor (reading R1: a reactor rig's 1.1 in J100640).
 */
public enum SecurityBand {
    HIGH, LOW, NULL_OR_WORMHOLE;

    /**
     * The band of a system's security status as the game shows it, rounded to one decimal: 0.5 and above is high-sec,
     * 0.1 to 0.4 low-sec, and 0.0 and below null-sec. The rounding is the community's rule and has not been checked in
     * the game for a system near a boundary.
     */
    public static SecurityBand of(BigDecimal security) {
        var shown = security.setScale(1, RoundingMode.HALF_UP);
        if (shown.compareTo(new BigDecimal("0.5")) >= 0) {
            return HIGH;
        }
        return shown.signum() > 0 ? LOW : NULL_OR_WORMHOLE;
    }
}
