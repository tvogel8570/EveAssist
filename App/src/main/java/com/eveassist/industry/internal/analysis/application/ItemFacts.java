package com.eveassist.industry.internal.analysis.application;

import com.eveassist.sde.TechLevel;
import java.util.Set;

/**
 * What the panel beside a result filters an item by, from the SDE.
 *
 * @param groups the item's market group and every group above it
 * @param techLevel its tech level, or null when the SDE says none
 * @param invented whether it is built from invented copies
 */
public record ItemFacts(Set<Integer> groups, TechLevel techLevel, boolean invented) {

    /** An item the SDE says nothing about. */
    public static final ItemFacts UNKNOWN = new ItemFacts(Set.of(), null, false);

    public ItemFacts {
        groups = Set.copyOf(groups);
    }
}
