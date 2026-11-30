package com.eveassist.industry.internal.analysis.application;

import com.eveassist.identity.ReadsNoAccountData;
import com.eveassist.industry.internal.analysis.domain.ResultFilters;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Applies the filters to a result, and counts what each hides, in the order the page says it. */
@Component
@ReadsNoAccountData
class ResultFiltering {

    ResultList apply(List<AnalysisRow> all, ResultFilters filters) {
        var shown = new ArrayList<AnalysisRow>();
        int belowVolume = 0;
        int unobtainable = 0;
        int noMarginHidden = 0;
        int withoutMargin = 0;
        for (var row : all) {
            var noMargin = row.marginPercent() == null;
            if (noMargin) {
                withoutMargin++;
            }
            if (below(row.traded(), filters)) {
                belowVolume++;
            } else if (row.unobtainable() && !filters.showUnobtainable()) {
                unobtainable++;
            } else if (noMargin && !filters.includeNoMargin()) {
                noMarginHidden++;
            } else {
                shown.add(row);
            }
        }
        return new ResultList(shown, all.size(), belowVolume, unobtainable, noMarginHidden, withoutMargin);
    }

    /** History that has not been collected says nothing, so it hides nothing. */
    private static boolean below(AnalysisRow.Traded traded, ResultFilters filters) {
        return traded != null && (traded.days() < filters.minDaysTraded()
                || traded.iskPerDay().compareTo(filters.minIskPerDay()) < 0);
    }
}
