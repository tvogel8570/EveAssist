package com.eveassist.sde;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The band follows the security status the game shows, rounded to one decimal. */
class SecurityBandTest {

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({
            "0.945913, HIGH", "0.5, HIGH", "0.45, HIGH",
            "0.449, LOW", "0.1, LOW", "0.05, LOW",
            "0.049, NULL_OR_WORMHOLE", "0.0, NULL_OR_WORMHOLE", "-0.99, NULL_OR_WORMHOLE"})
    void eachBand(String security, SecurityBand band) {
        assertThat(SecurityBand.of(new BigDecimal(security))).isEqualTo(band);
    }
}
