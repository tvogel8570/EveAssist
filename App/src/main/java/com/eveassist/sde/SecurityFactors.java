package com.eveassist.sde;

import java.math.BigDecimal;

/**
 * What a rig's bonus is multiplied by in each band (SDE attributes 2355, 2356 and 2357): a Tech I copy rig 1, 1.9 and 2.1,
 * a reactor rig 1.1 in null-sec and wormholes, a Thukker rig 0.1, 1.9 and 0.1.
 *
 * @param highSec null where the rig cannot be fitted in high-sec, as every rig the SDE gives no high-sec factor marks
 *        {@code disallowInHighSec} (checked 2026-12-02)
 */
public record SecurityFactors(BigDecimal highSec, BigDecimal lowSec, BigDecimal nullSec) {

    /** The factor in that band, or null where the rig cannot be fitted. */
    public BigDecimal in(SecurityBand band) {
        return switch (band) {
            case HIGH -> highSec;
            case LOW -> lowSec;
            case NULL_OR_WORMHOLE -> nullSec;
        };
    }
}
