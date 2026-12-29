package com.eveassist.planetary.internal.domain;

/** How much of a raw resource is missing for the factories to keep running until the extractors are restarted. */
public final class Shortfall {

    private Shortfall() {
    }

    /**
     * @param demandPerHour units of the raw resource the factories take in an hour
     * @param hours         from when the colony was last worked out to the restart
     * @param stored        units held then, processed goods counted as their raw
     * @param stillToCome   units the running program gives after that
     * @return the units missing, rounded up to a thousand; 0 when there is enough
     */
    public static long units(double demandPerHour, double hours, long stored, long stillToCome) {
        double missing = Math.max(0, demandPerHour * hours - stored - stillToCome);
        return (long) Math.ceil(missing / 1000 - 1e-9) * 1000;
    }
}
