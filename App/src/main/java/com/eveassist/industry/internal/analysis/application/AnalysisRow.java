package com.eveassist.industry.internal.analysis.application;

import com.eveassist.industry.internal.analysis.domain.ItemWarning;
import java.math.BigDecimal;
import java.util.List;

/**
 * One item of a stored result, as a list shows it. The figures that could not be worked out are null.
 *
 * @param traded null when the item's history had not been collected
 * @param unobtainable whether the item's own blueprint cannot be bought
 * @param inventionSeconds the expected time to invent its copies, null for an item whose blueprint is not invented
 */
public record AnalysisRow(
        int typeId, String name, int runs, long units, BigDecimal salePrice, BigDecimal costPerUnit,
        BigDecimal profitPerUnit, BigDecimal marginPercent, long seconds, Traded traded, boolean unobtainable,
        List<Warning> warnings, Long inventionSeconds) {

    /** What the item traded over the window, as it stood when the analysis ran. */
    public record Traded(int days, BigDecimal unitsPerDay, BigDecimal iskPerDay) {
    }

    /** A warning with the name of the item it is about, as it was when the analysis ran. */
    public record Warning(ItemWarning.Kind kind, int typeId, String name) {
    }

    public AnalysisRow {
        warnings = List.copyOf(warnings);
    }
}
