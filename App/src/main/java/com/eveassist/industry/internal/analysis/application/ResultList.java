package com.eveassist.industry.internal.analysis.application;

import java.util.List;

/**
 * A stored result as the filters list it, highest margin first and those without one last.
 *
 * @param total every item of the result
 * @param notMatching hidden by what the panel beside the list chooses
 * @param belowVolume hidden by the two volume filters
 * @param unobtainable of the rest, hidden because the blueprint cannot be bought
 * @param noMarginHidden of the rest, hidden for having no margin
 * @param withoutMargin how many of the whole result have no margin
 * @param researchGaps how many items of the whole result each problem of the research facility touches, for the page to
 *        say once with its fix rather than in every row: none chosen, or an index or a service it lacks
 */
public record ResultList(
        List<AnalysisRow> rows, int total, int notMatching, int belowVolume, int unobtainable, int noMarginHidden, int withoutMargin,
        java.util.Map<com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind, Integer> researchGaps) {

    /** The problems of the research facility, in the order the page says them. */
    public static final List<com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind> RESEARCH_GAPS = List.of(
            com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind.INVENTION_NOT_OFFERED,
            com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind.COPYING_NOT_OFFERED,
            com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind.INVENTION_MISSING_INDEX,
            com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind.COPYING_MISSING_INDEX,
            com.eveassist.industry.internal.analysis.domain.ItemWarning.Kind.NO_RESEARCH_FACILITY);

    public ResultList {
        rows = List.copyOf(rows);
        researchGaps = java.util.Map.copyOf(researchGaps);
    }
}
