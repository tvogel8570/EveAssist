package com.eveassist.planetary.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class PriceRiskTest {

    private static PriceRisk risk(String change, String slope, String... months) {
        var values = java.util.Arrays.stream(months).map(BigDecimal::new).toList();
        return PriceRisk.of(Steadiness.of(values).orElseThrow(),
                new Trend(change == null ? null : new BigDecimal(change), slope == null ? null : new BigDecimal(slope)));
    }

    @Test
    void measuresTheWorstMonthAgainstTheMean() {
        assertThat(risk(null, null, "80", "100", "120").worstPercent()).isEqualByComparingTo("-20");
    }

    @Test
    void isFallingWhenEitherThirtyDayFigureIsDownByATenth() {
        assertThat(List.of(risk("-10", "0", "100"), risk("0", "-12", "100"), risk(null, "-10", "100")))
                .allMatch(PriceRisk::falling);
        assertThat(List.of(risk("-9.9", "-9.9", "100"), risk(null, null, "100"))).noneMatch(PriceRisk::falling);
    }

    @Test
    void isJumpyFromASwingOfEightPercent() {
        assertThat(risk(null, null, "92", "108").jumpy()).isTrue();
        assertThat(risk(null, null, "93", "107").jumpy()).isFalse();
    }
}
