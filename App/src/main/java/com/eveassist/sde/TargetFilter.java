package com.eveassist.sde;

import java.util.Set;

/**
 * The products a bonus applies to, from the SDE's industry target filters: every type of these categories and groups. For
 * example {@code Medium T2 Ships}, or {@code Hybrid Reactions} (the group of Hybrid Polymers).
 */
public record TargetFilter(int id, String name, Set<Integer> categories, Set<Integer> groups) {

    public TargetFilter {
        categories = Set.copyOf(categories);
        groups = Set.copyOf(groups);
    }

    public boolean covers(int group, int category) {
        return groups.contains(group) || categories.contains(category);
    }
}
