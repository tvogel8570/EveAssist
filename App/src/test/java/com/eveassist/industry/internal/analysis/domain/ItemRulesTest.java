package com.eveassist.industry.internal.analysis.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.sde.ProductClass;
import com.eveassist.sde.ProductKind;
import com.eveassist.sde.TechLevel;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ItemRulesTest {

    @ParameterizedTest(name = "level {0} {1}, invented {2}: ME {3} TE {4}, {5} runs, ranked {6}, buildable as a part {7}")
    @CsvSource({
            "ONE,   OTHER,            false, 10, 20, 10, true,  true",
            "TWO,   OTHER,            true,   2,  4, 10, true,  false",
            "TWO,   OTHER,            false,  2,  4, 10, true,  true",
            "TWO,   POLARIZED_WEAPON, false,  2,  4, 10, true,  true",
            "THREE, OTHER,            false, 10, 20, 10, false, false",
            "ONE,   CAPITAL_SHIP,     false,  8,  8,  1, true,  true",
            "TWO,   CAPITAL_SHIP,     true,   8,  8,  1, true,  false",
            "ONE,   CAPITAL_PART,     false, 10, 10, 10, true,  true",
            "TWO,   CAPITAL_PART,     true,  10, 10, 10, true,  true",
            "ONE,   STRUCTURE,        false, 10, 20,  1, true,  true"})
    void eachKindOfItem(TechLevel level, ProductClass productClass, boolean invented, int me, int te, int runs,
            boolean ranked, boolean part) {
        var kind = new ProductKind(level, productClass, invented);

        assertThat(ItemRules.efficiency(kind)).isEqualTo(new ItemRules.Efficiency(me, te));
        assertThat(ItemRules.runs(kind)).isEqualTo(runs);
        assertThat(ItemRules.ranked(kind)).isEqualTo(ranked);
        assertThat(ItemRules.buildableAsPart(kind)).isEqualTo(part);
    }

    @Test
    void aCopyFromContractsIsCostedAtNoEfficiencyWhetherOrNotItHasAPrice() {
        var kind = new ProductKind(TechLevel.TWO, ProductClass.POLARIZED_WEAPON, false);

        assertThat(ItemRules.efficiency(kind, BlueprintOffer.contract(BigDecimal.ONE))).isEqualTo(new ItemRules.Efficiency(0, 0));
        assertThat(ItemRules.efficiency(kind, BlueprintOffer.NO_CONTRACT_PRICE)).isEqualTo(new ItemRules.Efficiency(0, 0));
        assertThat(ItemRules.efficiency(kind, BlueprintOffer.UNOBTAINABLE)).isEqualTo(new ItemRules.Efficiency(2, 4));
    }
}
