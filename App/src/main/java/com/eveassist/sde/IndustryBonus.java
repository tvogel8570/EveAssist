package com.eveassist.sde;

import java.math.BigDecimal;

/**
 * What a structure or a rig takes off one kind of an activity's jobs, from the SDE's industry modifier sources.
 *
 * @param targetFilter the {@link TargetFilter} of the products it applies to, or null for every job of the activity
 * @param percent the reduction in percent: 20 for a job 20% shorter. A structure's multiplier of 0.8 is 20. A rig's is
 *        before its scaling for the system's security ({@link SecurityFactors})
 */
public record IndustryBonus(IndustryActivity activity, Kind kind, Integer targetFilter, BigDecimal percent) {

    /** The percent is kept without trailing zeros and never with a negative scale (20, not 20.0 or 2E+1), so that equal
     * bonuses are equal records. */
    public IndustryBonus {
        if (activity == null || kind == null || percent == null) {
            throw new IllegalArgumentException("A bonus needs an activity, a kind and a percent");
        }
        percent = percent.stripTrailingZeros();
        if (percent.scale() < 0) {
            percent = percent.setScale(0);
        }
    }

    public enum Kind {
        MATERIAL, TIME, COST;

        /** The kind the SDE's industry modifier sources call {@code material}, {@code time} or {@code cost}. */
        public static Kind ofSdeName(String name) {
            return valueOf(name.toUpperCase(java.util.Locale.ROOT));
        }
    }
}
