package com.eveassist.planetary.internal.application;

import com.eveassist.planetary.internal.domain.ColonyLimit;
import com.eveassist.planetary.internal.domain.PlanetaryFees;
import java.math.BigDecimal;

/**
 * What the user asks the planner for.
 *
 * @param unitsPerHour the P2 one colony makes in an hour
 * @param leaveOutJumpy true to leave out the products whose price swings
 */
public record PlanRequest(int systemId, int pilots, int planetsPerPilot, ColonyLimit limit, BigDecimal unitsPerHour,
        PlanetaryFees fees, boolean leaveOutJumpy) {

    public static final int MOST_PILOTS = 100;
    public static final int MOST_PLANETS = 6;
    public static final BigDecimal MOST_PER_HOUR = BigDecimal.valueOf(1000);

    public PlanRequest {
        if (pilots < 1 || pilots > MOST_PILOTS || planetsPerPilot < 1 || planetsPerPilot > MOST_PLANETS
                || limit == null || fees == null || unitsPerHour == null || unitsPerHour.signum() <= 0
                || unitsPerHour.compareTo(MOST_PER_HOUR) > 0) {
            throw new IllegalArgumentException("The plan's figures are out of range");
        }
    }
}
