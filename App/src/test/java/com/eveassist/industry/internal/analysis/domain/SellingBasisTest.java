package com.eveassist.industry.internal.analysis.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.internal.project.domain.PriceSide;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SellingBasisTest {

    @Test
    void aSellersOwnSkillsAndStandingsSetTheMarketFeesAndNotTheContractFee() {
        var seller = new TradingProfile(0, 0, BigDecimal.TEN, BigDecimal.TEN);

        assertThat(SellingBasis.SELL_ORDER.startingFees(seller).salesTaxPercent()).isEqualByComparingTo("7.5");
        assertThat(SellingBasis.SELL_ORDER.startingFees(seller).brokerFeePercent()).isEqualByComparingTo("2.5");
        assertThat(SellingBasis.BUY_ORDER.startingFees(seller).percent()).isEqualByComparingTo("7.5");
        assertThat(SellingBasis.CONTRACT.startingFees(seller).percent()).isZero();
        assertThat(SellingBasis.CONTRACT.startingFees(seller).flatFee()).isEqualByComparingTo("10000");
    }

    @ParameterizedTest(name = "{0}: priced at {1}, tax {2}%, broker {3}%, flat {4}")
    @CsvSource({
            "SELL_ORDER, SELL,  3.375, 1.5, 0",
            "BUY_ORDER,  BUY,   3.375, 0,   0",
            "CONTRACT,   SPLIT, 0,     0,   10000",
            "NONE,       SELL,  0,     0,   0"})
    void eachBasisHasItsPriceAndStartingFees(SellingBasis basis, PriceSide side, String tax, String broker, String flat) {
        assertThat(basis.side()).isEqualTo(side);
        assertThat(basis.startingFees()).usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(new Fees(new BigDecimal(tax), new BigDecimal(broker), new BigDecimal(flat)));
    }
}
