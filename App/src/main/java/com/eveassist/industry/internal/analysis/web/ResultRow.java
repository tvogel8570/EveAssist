package com.eveassist.industry.internal.analysis.web;

import com.eveassist.industry.internal.analysis.application.AnalysisRow;
import com.eveassist.industry.internal.analysis.domain.ItemWarning;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

/** A row of the result with its warnings gathered by kind, so that a kind is said once with everything it is about. */
record ResultRow(AnalysisRow row, List<Notice> notices) {

    record Notice(String kind, String names) {
    }

    /** That no facility is chosen holds for every item alike, so the page says it once and the rows do not. */
    static ResultRow of(AnalysisRow row) {
        var byKind = row.warnings().stream().filter(warning -> warning.kind() != ItemWarning.Kind.NO_FACILITY)
                .collect(Collectors.groupingBy(warning -> warning.kind().name(), LinkedHashMap::new,
                        Collectors.mapping(AnalysisRow.Warning::name, Collectors.joining(", "))));
        return new ResultRow(row, byKind.entrySet().stream()
                .map(entry -> new Notice(entry.getKey(), entry.getValue())).toList());
    }
}
