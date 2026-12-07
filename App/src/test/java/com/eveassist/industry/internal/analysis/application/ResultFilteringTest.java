package com.eveassist.industry.internal.analysis.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.internal.analysis.domain.ItemWarning;
import com.eveassist.industry.internal.analysis.domain.ResultFilters;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResultFilteringTest {

    private static AnalysisRow row(int id, String margin, Integer days, String isk, boolean unobtainable) {
        return new AnalysisRow(id, "Item " + id, 10, 10, null, null, null, margin == null ? null : new BigDecimal(margin), 1,
                days == null ? null : new AnalysisRow.Traded(days, BigDecimal.ONE, new BigDecimal(isk)), unobtainable,
                List.of(), null);
    }

    private final List<AnalysisRow> rows = List.of(
            row(1, "50", 10, "10000000", false),
            row(2, "40", 9, "99000000", false),
            row(3, "30", 15, "9999999.99", false),
            row(4, "20", null, null, false),
            row(5, "10", 15, "99000000", true),
            row(6, null, 15, "99000000", false),
            row(7, null, 0, "0", true));

    private ResultList apply(int days, String isk, boolean unobtainable, boolean noMargin) {
        return new ResultFiltering().apply(rows, new ResultFilters(days, new BigDecimal(isk), unobtainable, noMargin));
    }

    private static List<Integer> ids(ResultList list) {
        return list.rows().stream().map(AnalysisRow::typeId).toList();
    }

    @Test
    void theDefaultsKeepWhatTradedEnoughAndWhatHasNoHistoryYetAndHideUnobtainableBlueprints() {
        var list = new ResultFiltering().apply(rows, ResultFilters.DEFAULTS);

        // 1 is exactly on both minimums; 2 is a day short, 3 a hundredth of ISK short; 4 has no history
        assertThat(ids(list)).containsExactly(1, 4, 6);
        assertThat(list.total()).isEqualTo(7);
        // 7 fails the volume filter first, so it is counted once
        assertThat(list.belowVolume()).isEqualTo(3);
        assertThat(list.unobtainable()).isEqualTo(1);
        assertThat(list.noMarginHidden()).isZero();
        assertThat(list.withoutMargin()).isEqualTo(2);
    }

    @Test
    void eachFilterCanBeOpenedOrClosed() {
        assertThat(ids(apply(0, "0", true, true))).containsExactly(1, 2, 3, 4, 5, 6, 7);
        assertThat(ids(apply(0, "0", false, true))).containsExactly(1, 2, 3, 4, 6);
        var withoutNoMargin = apply(0, "0", true, false);
        assertThat(ids(withoutNoMargin)).containsExactly(1, 2, 3, 4, 5);
        assertThat(withoutNoMargin.noMarginHidden()).isEqualTo(2);
        assertThat(ids(apply(15, "0", true, true))).containsExactly(3, 4, 5, 6);
    }

    // the panel beside the list: groups 4 (Ships) above 40 (Cruisers), and 9 (Ship Equipment)
    private static final java.util.Map<Integer, ItemFacts> FACTS = java.util.Map.of(
            1, new ItemFacts(java.util.Set.of(4, 40), com.eveassist.sde.TechLevel.ONE, false),
            2, new ItemFacts(java.util.Set.of(4, 40), com.eveassist.sde.TechLevel.TWO, true),
            3, new ItemFacts(java.util.Set.of(9), com.eveassist.sde.TechLevel.TWO, true),
            4, new ItemFacts(java.util.Set.of(9), com.eveassist.sde.TechLevel.ONE, false));

    private static AnalysisRow named(int id, String name, ItemWarning.Kind... warnings) {
        return new AnalysisRow(id, name, 10, 10, null, null, null, new BigDecimal("10"), 1, null, false,
                java.util.Arrays.stream(warnings).map(kind -> new AnalysisRow.Warning(kind, id, name)).toList(), null);
    }

    private final List<AnalysisRow> items = List.of(named(1, "Thorax"), named(2, "Phobos", ItemWarning.Kind.NO_RESEARCH_FACILITY),
            named(3, "Damage Control II", ItemWarning.Kind.UNPRICED_MATERIAL), named(4, "Damage Control I"));

    private ResultList panel(String name, java.util.Set<Integer> groups, java.util.Set<com.eveassist.sde.TechLevel> levels, boolean invented,
            boolean noFigure) {
        return new ResultFiltering().apply(items, new ResultFilters(0, BigDecimal.ZERO, true, true, name, groups, levels, invented, noFigure),
                type -> FACTS.getOrDefault(type, ItemFacts.UNKNOWN));
    }

    @Test
    void thePanelFiltersByNameGroupTechLevelInventedAndWhatHasNoFigureAndCountsWhatItHides() {
        // a part of the name, whatever its case
        assertThat(ids(panel("damage control", java.util.Set.of(), java.util.Set.of(), false, false))).containsExactly(3, 4);
        // a group takes what is under it: Ships holds the Cruisers
        var ships = panel("", java.util.Set.of(4), java.util.Set.of(), false, false);
        assertThat(ids(ships)).containsExactly(1, 2);
        assertThat(ships.notMatching()).isEqualTo(2);
        assertThat(ids(panel("", java.util.Set.of(4, 9), java.util.Set.of(), false, false))).containsExactly(1, 2, 3, 4);
        assertThat(ids(panel("", java.util.Set.of(), java.util.Set.of(com.eveassist.sde.TechLevel.TWO), false, false))).containsExactly(2, 3);
        assertThat(ids(panel("", java.util.Set.of(), java.util.Set.of(), true, false))).containsExactly(2, 3);
        // an unpriced material leaves no figure; an estimate alone does not
        assertThat(ids(panel("", java.util.Set.of(), java.util.Set.of(), false, true))).containsExactly(1, 2, 4);
        // each that is set must hold
        assertThat(ids(panel("o", java.util.Set.of(4), java.util.Set.of(), true, false))).containsExactly(2);
    }

    @Test
    void onlyMarkedListsTheMarkedItemsAndCountsTheRestAsNotMatching() {
        java.util.function.BiFunction<String, Boolean, ResultList> marked = (name, only) -> new ResultFiltering().apply(items,
                new ResultFilters(0, BigDecimal.ZERO, true, true, name, java.util.Set.of(), java.util.Set.of(), false, false, only),
                type -> FACTS.getOrDefault(type, ItemFacts.UNKNOWN), java.util.Set.of(2, 4));

        assertThat(ids(marked.apply("", true))).containsExactly(2, 4);
        assertThat(marked.apply("", true).notMatching()).isEqualTo(2);
        // with the name too: each that is set must hold
        assertThat(ids(marked.apply("damage", true))).containsExactly(4);
        // not chosen, the marks hide nothing
        assertThat(ids(marked.apply("", false))).containsExactly(1, 2, 3, 4);
    }

    @Test
    void aTechLevelFilterDoesNotMatchAnItemTheSdeGivesNoTechLevel() {
        // ItemFacts.UNKNOWN has a null tech level, and the filter holds an immutable set, whose contains(null) throws
        var list = new ResultFiltering().apply(items, new ResultFilters(0, BigDecimal.ZERO, true, true, "", java.util.Set.of(),
                java.util.Set.of(com.eveassist.sde.TechLevel.TWO), false, false), type -> ItemFacts.UNKNOWN);

        assertThat(list.rows()).isEmpty();
        assertThat(list.notMatching()).isEqualTo(4);
    }

    @Test
    void whatThePanelHidesIsNotCountedAgainByTheFiltersAfterIt() {
        var list = new ResultFiltering().apply(rows, new ResultFilters(10, new BigDecimal("10000000"), false, true, "", java.util.Set.of(4),
                java.util.Set.of(), false, false), type -> ItemFacts.UNKNOWN);

        // no item is in group 4 here, so all 7 are hidden by the panel and none by the volume filters
        assertThat(list.rows()).isEmpty();
        assertThat(list.notMatching()).isEqualTo(7);
        assertThat(list.belowVolume()).isZero();
        assertThat(list.unobtainable()).isZero();
    }
}
