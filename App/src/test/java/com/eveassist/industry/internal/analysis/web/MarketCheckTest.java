package com.eveassist.industry.internal.analysis.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.internal.analysis.application.AnalysisBreakdownV1;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class MarketCheckTest {

    private static final Instant READ = Instant.parse("2026-12-04T01:37:57Z");

    /** Simple Asteroid Mining Crystal Type B I in the t2 analysis of 2026-12-04, as documentation/jita-scammer.md works it out. */
    private static AnalysisBreakdownV1 crystal(AnalysisBreakdownV1.Market market) {
        return new AnalysisBreakdownV1(List.of(), List.of(), List.of(), new BigDecimal("6865000"), new BigDecimal("4.875"),
                BigDecimal.ZERO, List.of(), market);
    }

    private static final AnalysisBreakdownV1.Market CRYSTAL = new AnalysisBreakdownV1.Market(READ, 3,
            Instant.parse("2026-12-04T01:35:16Z"), new BigDecimal("140500"), 433L, new BigDecimal("106857.28"),
            new BigDecimal("895.7333"), new BigDecimal("92597.92"), new BigDecimal("93.776"), new BigDecimal("29.219"),
            new BigDecimal("8.469"));

    @Test
    void givesTheFiguresThePageShowsBesideThePrice() {
        var check = MarketCheck.of(crystal(CRYSTAL));

        assertThat(check.priceSetSecondsBefore()).isEqualTo(161L);
        assertThat(check.outsidePercentOfJita()).isEqualByComparingTo("2.0");
        assertThat(check.daysBelow()).isEqualByComparingTo("0.48");
        assertThat(check.jitaTimesTraded()).isEqualByComparingTo("64.2");
        assertThat(check.margins()).extracting(MarketCheck.MarginAt::price, MarketCheck.MarginAt::margin).containsExactly(
                org.assertj.core.groups.Tuple.tuple(new BigDecimal("6865000"), new BigDecimal("93.776")),
                org.assertj.core.groups.Tuple.tuple(new BigDecimal("140500"), new BigDecimal("29.219")),
                org.assertj.core.groups.Tuple.tuple(new BigDecimal("106857.28"), new BigDecimal("8.469")));
    }

    @Test
    void theLadderPutsThePricesInOrderOnALogScaleWithNeighboursInDifferentLanes() {
        var marks = MarketCheck.of(crystal(CRYSTAL)).marks();

        assertThat(marks).extracting(MarketCheck.Mark::kind).containsExactly("cost", "traded", "elsewhere", "jita");
        assertThat(marks).extracting(MarketCheck.Mark::value).containsExactly("92.6k", "106.9k", "140.5k", "6.87M");
        assertThat(marks).extracting(MarketCheck.Mark::labelY).doesNotHaveDuplicates();
        // the cheapest and the dearest are half a step in from the ends: log10(1.5) of the whole span
        double span = Math.log10(6865000 * 1.5) - Math.log10(92597.92 / 1.5);
        int inner = MarketCheck.WIDTH - 32;
        assertThat(marks.getFirst().x()).isCloseTo(16 + Math.log10(1.5) / span * inner, org.assertj.core.data.Offset.offset(0.1));
        assertThat(marks.getLast().x()).isCloseTo(MarketCheck.WIDTH - 16 - Math.log10(1.5) / span * inner, org.assertj.core.data.Offset.offset(0.1));
        // a log scale: the three prices near 100k sit close together, and Jita far off
        assertThat(marks.get(2).x() - marks.get(0).x()).isLessThan(marks.get(3).x() - marks.get(2).x());
    }

    @Test
    void figuresTheMarketDataLackedAreLeftOutAndNoLadderIsDrawnFromOnePrice() {
        var check = MarketCheck.of(crystal(new AnalysisBreakdownV1.Market(READ, null, null, null, null, null, null,
                new BigDecimal("92597.92"), new BigDecimal("93.776"), null, null)));

        assertThat(check.priceSetSecondsBefore()).isNull();
        assertThat(check.outsidePercentOfJita()).isNull();
        assertThat(check.daysBelow()).isNull();
        assertThat(check.jitaTimesTraded()).isNull();
        // the cost and Jita: two prices are a ladder
        assertThat(check.marks()).extracting(MarketCheck.Mark::kind).containsExactly("cost", "jita");
        assertThat(MarketCheck.marks(null, null, null, new BigDecimal("5"))).isEmpty();
    }

    @Test
    void aBreakdownStoredBeforeTheMarketFiguresHasNoMarketCheck() {
        assertThat(MarketCheck.of(crystal(null))).isNull();
    }
}
