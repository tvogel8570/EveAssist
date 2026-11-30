package com.eveassist.industry.internal.analysis.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TradingProfileTest {

    private static TradingProfile profile(int accounting, int brokerRelations, String faction, String corporation) {
        return new TradingProfile(accounting, brokerRelations, new BigDecimal(faction), new BigDecimal(corporation));
    }

    @ParameterizedTest(name = "Accounting {0}, Broker Relations {1}, standings {2} and {3}: tax {4}%, broker {5}%")
    @CsvSource({
            "0, 0,   0,   0, 7.5,   3",
            "1, 1,   0,   0, 6.675, 2.7",
            "5, 5,   0,   0, 3.375, 1.5",
            "5, 5,  10,   0, 3.375, 1.2",
            "5, 5,   0,  10, 3.375, 1.3",
            "5, 5,  10,  10, 3.375, 1.0",
            "5, 5, 4.5, 2.5, 3.375, 1.315",
            "0, 0, -10, -10, 7.5,   3.5"})
    void theFees(int accounting, int brokerRelations, String faction, String corporation, String tax, String broker) {
        var profile = profile(accounting, brokerRelations, faction, corporation);

        assertThat(profile.salesTaxPercent()).isEqualByComparingTo(tax);
        assertThat(profile.brokerFeePercent()).isEqualByComparingTo(broker);
    }

    @Test
    void anAnalysisAssumesBothSkillsAtFiveAndNoStandings() {
        assertThat(TradingProfile.ASSUMED).isEqualTo(new TradingProfile(5, 5, BigDecimal.ZERO, BigDecimal.ZERO));
    }

    @Test
    void skillsAndStandingsHaveTheirLimits() {
        for (var skill : new int[] {-1, 6}) {
            assertThatThrownBy(() -> profile(skill, 0, "0", "0")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> profile(0, skill, "0", "0")).isInstanceOf(IllegalArgumentException.class);
        }
        for (var standing : new String[] {"-10.01", "10.01"}) {
            assertThatThrownBy(() -> profile(0, 0, standing, "0")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> profile(0, 0, "0", standing)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> new TradingProfile(0, 0, null, BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }
}
