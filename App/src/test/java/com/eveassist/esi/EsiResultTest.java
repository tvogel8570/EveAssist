package com.eveassist.esi;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EsiResultTest {

    /** The prod alarm's pattern in alarms.sh: a WARN line that holds "failed". */
    @Test
    void theFailureLineHoldsTheWordTheAlarmCounts() {
        assertThat(EsiResult.failureLine("order book", "ESI answered 503"))
                .isEqualTo("ESI fetch failed (order book): ESI answered 503")
                .contains("failed");
    }
}
