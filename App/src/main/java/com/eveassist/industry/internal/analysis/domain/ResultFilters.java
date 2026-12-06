package com.eveassist.industry.internal.analysis.domain;

import java.math.BigDecimal;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Which items of a stored result are listed. Changing them lists differently and needs no new run. An item whose history
 * has not been collected yet is not hidden by the two volume filters.
 *
 * @param minDaysTraded the fewest of the window's days with a trade
 * @param minIskPerDay the least ISK traded a day
 * @param showUnobtainable whether items whose blueprint cannot be bought are listed
 * @param includeNoMargin whether items without a margin are listed
 * @param name what an item's name contains, ignoring case, or empty for any name
 * @param groups the market groups an item is in, under any of them, or empty for any group
 * @param techLevels the tech levels listed, or empty for any
 * @param onlyInvented whether only items built from invented copies are listed
 * @param hideNoFigure whether items with a warning of no figure are hidden
 * @param onlyMarked whether only the items the user marked are listed
 */
@ValueObject
public record ResultFilters(int minDaysTraded, BigDecimal minIskPerDay, boolean showUnobtainable, boolean includeNoMargin,
                            String name, java.util.Set<Integer> groups, java.util.Set<com.eveassist.sde.TechLevel> techLevels,
                            boolean onlyInvented, boolean hideNoFigure, boolean onlyMarked) {

    /** The longest name filter, which no item's name is near. */
    public static final int LONGEST_NAME = 100;

    /** With the marked items not chosen. */
    public ResultFilters(int minDaysTraded, BigDecimal minIskPerDay, boolean showUnobtainable, boolean includeNoMargin, String name,
                         java.util.Set<Integer> groups, java.util.Set<com.eveassist.sde.TechLevel> techLevels, boolean onlyInvented,
                         boolean hideNoFigure) {
        this(minDaysTraded, minIskPerDay, showUnobtainable, includeNoMargin, name, groups, techLevels, onlyInvented, hideNoFigure, false);
    }

    /** The volume filters and the two boxes alone, with nothing chosen in the panel beside the list. */
    public ResultFilters(int minDaysTraded, BigDecimal minIskPerDay, boolean showUnobtainable, boolean includeNoMargin) {
        this(minDaysTraded, minIskPerDay, showUnobtainable, includeNoMargin, "", java.util.Set.of(), java.util.Set.of(), false, false,
                false);
    }

    /** Whether anything is chosen in the panel beside the list (the developer's option C, 2026-12-03). */
    public boolean panelChosen() {
        return !name.isEmpty() || !groups.isEmpty() || !techLevels.isEmpty() || onlyInvented || hideNoFigure || onlyMarked;
    }

    /** Far above any real trade, and well within what the database column holds. */
    private static final BigDecimal MOST_ISK = new BigDecimal("1000000000000000");

    /** The defaults came from measuring real market data (agreed with the developer, 2026-11-26). */
    public static final ResultFilters DEFAULTS = new ResultFilters(10, new BigDecimal("10000000"), false, true);

    public static final int MOST_DAYS = 15;

    public ResultFilters {
        if (minDaysTraded < 0 || minDaysTraded > MOST_DAYS) {
            throw new IllegalArgumentException("The days traded are from 0 to " + MOST_DAYS);
        }
        if (minIskPerDay == null || minIskPerDay.signum() < 0) {
            throw new IllegalArgumentException("The ISK a day is 0 or more");
        }
        name = name == null ? "" : name.strip();
        if (name.length() > LONGEST_NAME) {
            throw new IllegalArgumentException("The name filter is at most " + LONGEST_NAME + " characters");
        }
        groups = groups == null ? java.util.Set.of() : java.util.Set.copyOf(groups);
        techLevels = techLevels == null ? java.util.Set.of() : java.util.Set.copyOf(techLevels);
    }

    /** Refuses an amount too large to store, for a value as it is entered. */
    public void requireEnterable() {
        if (minIskPerDay.compareTo(MOST_ISK) > 0) {
            throw new IllegalArgumentException("The ISK a day is at most " + MOST_ISK);
        }
    }
}
