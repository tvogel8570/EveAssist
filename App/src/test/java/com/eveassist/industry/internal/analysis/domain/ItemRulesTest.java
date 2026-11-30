package com.eveassist.industry.internal.analysis.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.sde.ProductClass;
import com.eveassist.sde.ProductKind;
import com.eveassist.sde.TechLevel;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ItemRulesTest {

    @ParameterizedTest(name = "level {0} {1}: ME {2} TE {3}, {4} runs, ranked {5}, buildable as a part {6}")
    @CsvSource({
            "ONE,   OTHER,        10, 20, 10, true,  true",
            "TWO,   OTHER,         2,  4, 10, false, false",
            "THREE, OTHER,        10, 20, 10, false, false",
            "ONE,   CAPITAL_SHIP,  8,  8,  1, true,  true",
            "TWO,   CAPITAL_SHIP,  8,  8,  1, false, false",
            "ONE,   CAPITAL_PART, 10, 10, 10, true,  true",
            "TWO,   CAPITAL_PART, 10, 10, 10, false, true",
            "ONE,   STRUCTURE,    10, 20,  1, true,  true"})
    void eachKindOfItem(TechLevel level, ProductClass productClass, int me, int te, int runs, boolean ranked, boolean part) {
        var kind = new ProductKind(level, productClass);

        assertThat(ItemRules.efficiency(kind)).isEqualTo(new ItemRules.Efficiency(me, te));
        assertThat(ItemRules.runs(kind)).isEqualTo(runs);
        assertThat(ItemRules.ranked(kind)).isEqualTo(ranked);
        assertThat(ItemRules.buildableAsPart(kind)).isEqualTo(part);
    }
}
