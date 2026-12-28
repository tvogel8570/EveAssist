package com.eveassist.planetary.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The totals the game client showed for these programs (2026-12-27). */
class ExtractionTest {

    @Test
    void givesWhatTheClientShows() {
        assertThat(Extraction.total(19180, 900, 4)).isEqualTo(76026);
        assertThat(Extraction.total(9897, 3600, 96)).isEqualTo(1619153);
        assertThat(Extraction.total(9110, 3600, 96)).isEqualTo(1472083);
    }
}
