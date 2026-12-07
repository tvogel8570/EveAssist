package com.eveassist.industry.internal.analysis.application;

import com.eveassist.identity.ReadsNoAccountData;
import com.eveassist.industry.internal.analysis.domain.ResultFilters;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Applies the filters to a result, and counts what each hides, in the order the page says it: what the panel beside the
 * list chooses first, then the volume filters and the two boxes.
 */
@Component
@ReadsNoAccountData
class ResultFiltering {

    ResultList apply(List<AnalysisRow> all, ResultFilters filters) {
        return apply(all, filters, type -> ItemFacts.UNKNOWN);
    }

    ResultList apply(List<AnalysisRow> all, ResultFilters filters, java.util.function.IntFunction<ItemFacts> facts) {
        return apply(all, filters, facts, java.util.Set.of());
    }

    /**
     * @param facts what the SDE says of an item, by type id, for the panel's groups, tech levels and invented items
     * @param marked the type ids of the items the user marked
     */
    ResultList apply(List<AnalysisRow> all, ResultFilters filters, java.util.function.IntFunction<ItemFacts> facts,
            java.util.Set<Integer> marked) {
        var shown = new ArrayList<AnalysisRow>();
        int notMatching = 0;
        int belowVolume = 0;
        int unobtainable = 0;
        int noMarginHidden = 0;
        int withoutMargin = 0;
        var researchGaps = new java.util.EnumMap<com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind, Integer>(
                com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind.class);
        var name = filters.name().toLowerCase(java.util.Locale.ROOT);
        for (var row : all) {
            row.warnings().stream().map(AnalysisRow.Warning::kind).filter(ResultList.RESEARCH_GAPS::contains).distinct()
                    .forEach(kind -> researchGaps.merge(kind, 1, Integer::sum));
            var noMargin = row.marginPercent() == null;
            if (noMargin) {
                withoutMargin++;
            }
            if (!matches(row, filters, name, facts.apply(row.typeId())) || filters.onlyMarked() && !marked.contains(row.typeId())) {
                notMatching++;
            } else if (below(row.traded(), filters)) {
                belowVolume++;
            } else if (row.unobtainable() && !filters.showUnobtainable()) {
                unobtainable++;
            } else if (noMargin && !filters.includeNoMargin()) {
                noMarginHidden++;
            } else {
                shown.add(row);
            }
        }
        return new ResultList(shown, all.size(), notMatching, belowVolume, unobtainable, noMarginHidden, withoutMargin, researchGaps);
    }

    /** What the panel chooses: each of its filters that is set must hold. */
    private static boolean matches(AnalysisRow row, ResultFilters filters, String name, ItemFacts facts) {
        if (!name.isEmpty() && !row.name().toLowerCase(java.util.Locale.ROOT).contains(name)) {
            return false;
        }
        if (!filters.groups().isEmpty() && filters.groups().stream().noneMatch(facts.groups()::contains)) {
            return false;
        }
        // an item the SDE gives no tech level (ItemFacts.UNKNOWN) matches no tech level, and an immutable set's contains(null) throws
        if (!filters.techLevels().isEmpty() && (facts.techLevel() == null || !filters.techLevels().contains(facts.techLevel()))) {
            return false;
        }
        if (filters.onlyInvented() && !facts.invented()) {
            return false;
        }
        return !filters.hideNoFigure() || row.warnings().stream()
                .noneMatch(warning -> warning.kind().category() == com.eveassist.industry.internal.analysis.domain.ItemWarning.Category.NO_FIGURE);
    }

    /** History that has not been collected says nothing, so it hides nothing. */
    private static boolean below(AnalysisRow.Traded traded, ResultFilters filters) {
        return traded != null && (traded.days() < filters.minDaysTraded()
                || traded.iskPerDay().compareTo(filters.minIskPerDay()) < 0);
    }
}
