package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.inventory.Holding;

/**
 * Somewhere a missing item can be gathered from.
 *
 * @param usedBy the name of the other live project whose container it is in, or null
 */
public record GatherPlace(Holding holding, String usedBy) {
}
