package com.eveassist.industry.internal.project.costing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.internal.project.costing.domain.ProjectWarning.Kind;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;

/** Which warnings block a quote: every gap does, and a notice does not. */
class ProjectWarningTest {

    @Test
    void onlyTheNoticesLeaveAQuoteAllowed() {
        var notices = EnumSet.of(Kind.USES_ORIGINAL, Kind.TIME_BOUND_NOT_MET, Kind.MISSING_ADJUSTED_PRICE, Kind.CONTRACT_BLUEPRINT);

        for (var kind : Kind.values()) {
            assertThat(kind.blocksQuote()).as(kind.name()).isEqualTo(!notices.contains(kind));
        }
    }
}
