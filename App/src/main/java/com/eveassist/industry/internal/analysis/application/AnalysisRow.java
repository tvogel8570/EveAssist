package com.eveassist.industry.internal.analysis.application;

import com.eveassist.industry.internal.analysis.domain.ItemWarning;
import java.math.BigDecimal;
import java.util.List;

/** One item of a stored result, as a list shows it. The figures that could not be worked out are null. */
public record AnalysisRow(
        int typeId, String name, int runs, long units, BigDecimal salePrice, BigDecimal costPerUnit,
        BigDecimal profitPerUnit, BigDecimal marginPercent, long seconds, List<Warning> warnings) {

    /** A warning with the name of the item it is about, as it was when the analysis ran. */
    public record Warning(ItemWarning.Kind kind, int typeId, String name) {
    }

    public AnalysisRow {
        warnings = List.copyOf(warnings);
    }
}
