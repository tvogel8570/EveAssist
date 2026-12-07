package com.eveassist.industry.internal.facility.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.internal.facility.domain.TaxCategory.ManufacturingClass;
import com.eveassist.industry.internal.facility.domain.TaxCategory.ReactionKind;
import com.eveassist.sde.IndustryActivity;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TaxCategoryTest {

    @ParameterizedTest(name = "{0} {1} {2} is {3}")
    @CsvSource(nullValues = "-", value = {
            "MANUFACTURING, ORDINARY, -, MANUFACTURING",
            "MANUFACTURING, CAPITAL, -, MANUFACTURING_CAPITALS",
            "MANUFACTURING, SUPER_CAPITAL, -, MANUFACTURING_SUPER_CAPITALS",
            "RESEARCH_MATERIAL, ORDINARY, -, RESEARCH",
            "RESEARCH_TIME, ORDINARY, -, RESEARCH",
            "COPYING, ORDINARY, -, RESEARCH",
            "INVENTION, ORDINARY, -, INVENTION",
            "REACTION, ORDINARY, BIOCHEMICAL, BIOCHEMICAL_REACTIONS",
            "REACTION, ORDINARY, HYBRID, HYBRID_REACTIONS",
            "REACTION, ORDINARY, COMPOSITE, COMPOSITE_REACTIONS"})
    void eachJobsCategory(IndustryActivity activity, ManufacturingClass manufacturing, ReactionKind reaction, TaxCategory expected) {
        assertThat(TaxCategory.of(activity, manufacturing, reaction)).isEqualTo(expected);
    }
}
