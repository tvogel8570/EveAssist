package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.inventory.StockContainer;

/**
 * A container that could be linked.
 *
 * @param usedBy        the name of the live project that holds it, or null when it is free
 * @param kinds         how many kinds of item it holds that count as stock
 * @param facilityKnown whether one of the viewer's facilities is already said to be where it is
 */
public record ContainerChoice(StockContainer container, String usedBy, int kinds, boolean facilityKnown) {
}
