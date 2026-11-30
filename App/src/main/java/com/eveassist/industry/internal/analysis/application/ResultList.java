package com.eveassist.industry.internal.analysis.application;

import java.util.List;

/**
 * A stored result as the filters list it, highest margin first and those without one last.
 *
 * @param total every item of the result
 * @param belowVolume hidden by the two volume filters
 * @param unobtainable of the rest, hidden because the blueprint cannot be bought
 * @param noMarginHidden of the rest, hidden for having no margin
 * @param withoutMargin how many of the whole result have no margin
 */
public record ResultList(
        List<AnalysisRow> rows, int total, int belowVolume, int unobtainable, int noMarginHidden, int withoutMargin) {

    public ResultList {
        rows = List.copyOf(rows);
    }
}
