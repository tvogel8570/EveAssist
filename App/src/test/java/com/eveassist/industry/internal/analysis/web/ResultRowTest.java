package com.eveassist.industry.internal.analysis.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.internal.analysis.application.AnalysisRow;
import com.eveassist.industry.internal.analysis.domain.ItemWarning;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A row's warnings counted by category, worst first, as option C of documentation/mockups/analysis-warnings.html. */
class ResultRowTest {

    private static AnalysisRow row(AnalysisRow.Warning... warnings) {
        return new AnalysisRow(1, "Item", 10, 10, null, null, null, null, 1, null, false, List.of(warnings), null);
    }

    private static AnalysisRow.Warning warning(ItemWarning.Kind kind, String name) {
        return new AnalysisRow.Warning(kind, 1, name);
    }

    @Test
    void warningsAreCountedByCategoryWorstFirstAndTheResearchGapsAndFacilitiesAreSaidOnceAbove() {
        var row = ResultRow.of(row(warning(ItemWarning.Kind.PRICE_ABOVE_TRADED, "Item"), warning(ItemWarning.Kind.CONTRACT_BLUEPRINT, "Item"),
                warning(ItemWarning.Kind.UNPRICED_MATERIAL, "Ore"), warning(ItemWarning.Kind.UNPRICED_MATERIAL, "Gas"),
                warning(ItemWarning.Kind.INVENTION_MISSING_INDEX, "Item"), warning(ItemWarning.Kind.COPYING_MISSING_INDEX, "Item"),
                warning(ItemWarning.Kind.NO_RESEARCH_FACILITY, "Item"), warning(ItemWarning.Kind.NO_FACILITY, "Item")),
                (kind, names) -> kind + ": " + names);

        // one kind is one warning whatever it names, and the two research gaps are one
        assertThat(row.counts()).extracting(ResultRow.Count::category, ResultRow.Count::count).containsExactly(
                org.assertj.core.groups.Tuple.tuple(ItemWarning.Category.NO_FIGURE, 2),
                org.assertj.core.groups.Tuple.tuple(ItemWarning.Category.ROUGH, 1),
                org.assertj.core.groups.Tuple.tuple(ItemWarning.Category.MARKET, 1));
        assertThat(row.notices()).extracting(ResultRow.Notice::text)
                .startsWith("UNPRICED_MATERIAL: Ore, Gas").contains("RESEARCH_GAP: Item, Item").endsWith("PRICE_ABOVE_TRADED: Item");
        assertThat(row.counts().getFirst().texts()).isEqualTo("UNPRICED_MATERIAL: Ore, Gas · RESEARCH_GAP: Item, Item");
    }
}
