package com.eveassist.industry.internal.analysis.application;

import com.eveassist.sde.TechLevel;
import java.util.List;
import java.util.Map;

/**
 * What the panel beside a result offers, counted over the whole result.
 *
 * @param groups the market groups its items are in, with how many items each holds
 * @param techLevels how many items are at each tech level
 * @param invented how many items are built from invented copies
 * @param noFigure how many items have a warning of no figure
 * @param marked how many items the user marked
 */
public record ResultPanel(List<BranchNode> groups, Map<TechLevel, Integer> techLevels, int invented, int noFigure, int marked) {

    public ResultPanel {
        groups = List.copyOf(groups);
        techLevels = Map.copyOf(techLevels);
    }

    /** How many items are at a tech level, 0 for none. */
    public int at(TechLevel level) {
        return techLevels.getOrDefault(level, 0);
    }
}
