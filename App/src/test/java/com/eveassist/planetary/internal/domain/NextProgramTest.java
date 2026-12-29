package com.eveassist.planetary.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NextProgramTest {

    @Test
    void asksForTheWholeRunAndALittleMoreWithNothingLeft() {
        assertThat(NextProgram.units(12_000, 120, 0, 0, 0)).isEqualTo(1_469_000);
    }

    @Test
    void takesOffWhatIsStoredAndStillToComeLessWhatIsUsedBeforeTheRestart() {
        // 500,000 held and 900,000 to come, 100 hours of 12,000 used: 200,000 left
        assertThat(NextProgram.units(12_000, 120, 500_000, 900_000, 100)).isEqualTo(1_269_000);
    }

    @Test
    void neverCountsMissingStockAgainstTheNextProgram() {
        assertThat(NextProgram.units(12_000, 120, 0, 0, 100)).isEqualTo(1_469_000);
    }

    @Test
    void asksForNothingWhenEnoughIsAlreadyThere() {
        assertThat(NextProgram.units(12_000, 120, 2_000_000, 0, 0)).isZero();
    }
}
