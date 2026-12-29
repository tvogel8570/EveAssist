package com.eveassist.planetary.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class NetValueTest {

    private static BigDecimal isk(String value) {
        return new BigDecimal(value);
    }

    private static BigDecimal net(String price, String customsValue, String p1Units, boolean factory) {
        return NetValue.perP1(isk(price), isk(customsValue), isk(p1Units), isk("400"), factory, PlanetaryFees.DEFAULT);
    }

    @Test
    void takesTheFeesAndTheExportTaxOffAP1() {
        // 500 less 4.875% is 475.625, and 5% of 400 is 20
        assertThat(net("500", "400", "1", false)).isEqualByComparingTo("455.625");
    }

    @Test
    void dividesByTheP1UnitsInOneItem() {
        // 9,512.5 less 360, over 16
        assertThat(net("10000", "7200", "16", false)).isEqualByComparingTo("572.03125");
    }

    @Test
    void takesOffTheTaxOnMovingTheP1ToAFactory() {
        // 16 units at 5% of 400, once out and half in, is 480 more
        assertThat(net("10000", "7200", "16", true)).isEqualByComparingTo("542.03125");
    }

    @Test
    void refusesFeesThatAreNotPercentages() {
        assertThatThrownBy(() -> new PlanetaryFees(isk("-1"), isk("1"), isk("5")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PlanetaryFees(isk("60"), isk("50"), isk("5")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PlanetaryFees(isk("1"), isk("1"), isk("101")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void saysHowSteadyMonthlyFiguresWere() {
        var steadiness = Steadiness.of(List.of(isk("90"), isk("110"))).orElseThrow();

        assertThat(steadiness.mean()).isEqualByComparingTo("100");
        assertThat(steadiness.worst()).isEqualByComparingTo("90");
        assertThat(steadiness.best()).isEqualByComparingTo("110");
        assertThat(steadiness.swingPercent()).isEqualByComparingTo("10");
        assertThat(steadiness.months()).isEqualTo(2);
        assertThat(Steadiness.of(List.of())).isEmpty();
        assertThat(Steadiness.of(List.of(isk("-5"))).orElseThrow().swingPercent()).isNull();
    }
}
