package com.eveassist.planetary.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ShortfallTest {

    @Test
    void isWhatTheFactoriesTakeBeyondWhatIsHeldAndStillToCome() {
        // 1,440,000 taken, 500,000 held and 900,000 to come
        assertThat(Shortfall.units(12_000, 120, 500_000, 900_000)).isEqualTo(40_000);
    }

    @Test
    void isNothingWithEnoughOrMore() {
        assertThat(Shortfall.units(12_000, 120, 540_000, 900_000)).isZero();
        assertThat(Shortfall.units(12_000, 120, 2_000_000, 0)).isZero();
    }

    @Test
    void roundsUpToAThousand() {
        assertThat(Shortfall.units(12_000, 120, 0, 1_439_999)).isEqualTo(1_000);
    }
}
