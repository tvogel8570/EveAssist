package com.eveassist.industry.internal.analysis.web;

import com.eveassist.industry.internal.analysis.application.AnalysisRow;
import com.eveassist.industry.internal.analysis.application.ResultList;
import com.eveassist.industry.internal.analysis.domain.ItemWarning;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

/**
 * A row of the result with its warnings gathered by kind, so that a kind is said once with everything it is about, and by
 * category, which the row shows as an icon and a count; the warnings themselves are listed in the row that opens under it
 * (option C of documentation/mockups/analysis-warnings.html, the developer, 2026-12-03).
 */
record ResultRow(AnalysisRow row, List<Notice> notices) {

    /** What a warning means for the item's figures, worst first. */
    enum Category {
        /** The item has no cost or no margin, or its blueprint cannot be had: its margin does not count. */
        NO_FIGURE,
        /** The figure is an estimate, or leaves something out. */
        ROUGH,
        /** The figure is sound, but the market may not pay the price. */
        MARKET
    }

    /** @param text the warning as the page says it in full */
    record Notice(String kind, Category category, String text) {
    }

    /** The warnings of one category, as the row counts them. */
    record Count(Category category, List<Notice> notices) {

        public int count() {
            return notices.size();
        }

        /** The warnings in full, for the count's tooltip. */
        public String texts() {
            return notices.stream().map(Notice::text).collect(Collectors.joining(" · "));
        }
    }

    /** The categories that have warnings, worst first. */
    public List<Count> counts() {
        return Arrays.stream(Category.values())
                .map(category -> new Count(category, notices.stream().filter(notice -> notice.category() == category).toList()))
                .filter(count -> count.count() > 0).toList();
    }

    /** Every kind of warning has a category; a new kind does not compile until it is given one. */
    static Category categoryOf(ItemWarning.Kind kind) {
        return switch (kind) {
            case UNPRICED_MATERIAL, UNPRICED_BLUEPRINT, NO_SALE_PRICE, UNOBTAINABLE_BLUEPRINT, MISSING_COST_INDEX, NOT_OFFERED,
                 NO_FACILITY, NO_RESEARCH_FACILITY, COPYING_MISSING_INDEX, COPYING_NOT_OFFERED, INVENTION_MISSING_INDEX,
                 INVENTION_NOT_OFFERED -> Category.NO_FIGURE;
            case UNPRICED_SURPLUS, MISSING_ADJUSTED_PRICE, MISSING_VOLUME, CONTRACT_BLUEPRINT, EARLIER_CONTRACT_PRICE,
                 INVENTION_ESTIMATED -> Category.ROUGH;
            case PRICE_ABOVE_TRADED -> Category.MARKET;
        };
    }

    /**
     * That no facility or no research facility is chosen holds for every item alike, so the page says it once and the rows
     * do not; what the research facility lacks is one warning in a row, said in full above the list.
     *
     * @param text the page's sentence for a kind of warning with the names it is about
     */
    static ResultRow of(AnalysisRow row, BiFunction<String, String, String> text) {
        var byKind = new LinkedHashMap<String, List<AnalysisRow.Warning>>();
        row.warnings().stream()
                .filter(warning -> warning.kind() != ItemWarning.Kind.NO_FACILITY && warning.kind() != ItemWarning.Kind.NO_RESEARCH_FACILITY)
                .forEach(warning -> byKind.computeIfAbsent(ResultList.RESEARCH_GAPS.contains(warning.kind()) ? "RESEARCH_GAP"
                        : warning.kind().name(), key -> new java.util.ArrayList<>()).add(warning));
        var notices = byKind.entrySet().stream()
                .map(entry -> new Notice(entry.getKey(), categoryOf(entry.getValue().getFirst().kind()),
                        text.apply(entry.getKey(), entry.getValue().stream().map(AnalysisRow.Warning::name).collect(Collectors.joining(", ")))))
                .sorted(Comparator.comparing(Notice::category))
                .toList();
        return new ResultRow(row, notices);
    }
}
