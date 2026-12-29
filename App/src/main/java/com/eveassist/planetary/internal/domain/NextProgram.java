package com.eveassist.planetary.internal.domain;

/**
 * How much the next extractor program has to give so that the factories run until the restart after it, counting what
 * will be left over when it starts.
 */
public final class NextProgram {

    /** Extra over what the factories take, for a restart that is a little late. */
    private static final double SLACK = 1.02;

    private NextProgram() {
    }

    /**
     * @param demandPerHour   units of the raw resource the factories take in an hour
     * @param runHours        hours from one restart to the next
     * @param stored          units held when the colony was last worked out, processed goods counted as their raw
     * @param stillToCome     units the running program gives after that
     * @param hoursToRestart  hours from then until the next program starts, 0 or less when it already has
     * @return units, rounded up to a thousand
     */
    public static long units(double demandPerHour, double runHours, long stored, long stillToCome,
            double hoursToRestart) {
        double left = Math.max(0, stored + stillToCome - demandPerHour * Math.max(0, hoursToRestart));
        double needed = Math.max(0, demandPerHour * runHours * SLACK - left);
        return (long) Math.ceil(needed / 1000 - 1e-9) * 1000;
    }
}
