package com.eveassist.industry.internal.analysis.application;

import java.time.Instant;

/**
 * The last run of an analysis.
 *
 * @param version the analysis's version that was run
 * @param withFacility whether a facility was chosen then, since deleting a facility clears it without changing the version
 * @param withResearchFacility whether a research facility was chosen then, for the same reason
 * @param pricesAsOf when the order book the prices come from was last confirmed current
 */
public record RunInfo(Instant ranAt, long version, String sdeVersion, boolean withFacility, boolean withResearchFacility,
                      Instant pricesAsOf) {
}
