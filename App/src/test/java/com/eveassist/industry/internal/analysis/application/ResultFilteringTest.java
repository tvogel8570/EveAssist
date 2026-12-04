package com.eveassist.industry.internal.analysis.application;

import static org.assertj.core.api.Assertions.assertThat;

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
}
