package com.eveassist.planetary.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.eveassist.IntegrationTest;
import com.eveassist.market.internal.MarketHistoryRepository;
import com.eveassist.market.internal.MonthSummary;
import com.eveassist.planetary.internal.domain.PlanetaryFees;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The ranking over the invented chain of sde-fixture.sql. The months are those of The Forge, which other tests use too,
 * so this clears that region's history first.
 */
class ProductRankingIT extends IntegrationTest {

    private static final int THE_FORGE = 10000002;
    private static final TypeId METAL = new TypeId(980011);
    private static final TypeId LIQUID = new TypeId(980012);
    private static final TypeId ALLOY = new TypeId(980021);
    private static final TypeId ASSEMBLY = new TypeId(980031);

    private static final TypeId SOLO = new TypeId(980032);

    @Autowired
    ProductRanking ranking;

    @Autowired
    MarketHistoryRepository repository;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void emptyTheForge() {
        for (var table : new String[] {"market_history", "market_history_month", "market_history_fetch"}) {
            jdbc.sql("DELETE FROM " + table + " WHERE region_id = :region").param("region", THE_FORGE).update();
        }
    }

    private void store(TypeId type, String... prices) {
        var months = Arrays.stream(prices).map(BigDecimal::new).toList();
        var summaries = new java.util.ArrayList<MonthSummary>();
        for (int i = 0; i < months.size(); i++) {
            var price = months.get(i);
            summaries.add(new MonthSummary(LocalDate.parse("2026-01-01").plusMonths(i), 10, 1, price, price, price, 1));
        }
        repository.store(THE_FORGE, type, List.of(), summaries, Instant.parse("2026-11-29T12:00:00Z"));
    }

    private List<RankedProduct> rank() {
        return ranking.rank(viewerFor(newSub()), PlanetaryFees.DEFAULT);
    }

    private static RankedProduct of(List<RankedProduct> ranked, TypeId type) {
        return ranked.stream().filter(product -> product.type().equals(type)).findFirst().orElseThrow();
    }

    @Test
    void ranksByNetPerP1AndPutsThoseWithNoFiguresLast() {
        store(METAL, "500");
        store(ALLOY, "10000");
        store(LIQUID);

        var ranked = rank();

        assertThat(ranked.subList(0, 2)).extracting(RankedProduct::type).containsExactly(ALLOY, METAL);
        assertThat(of(ranked, ALLOY).netPerP1().mean()).isEqualByComparingTo("572.03125");
        assertThat(of(ranked, METAL).netPerP1().mean()).isEqualByComparingTo("455.625");
        // read and never traded is not the same as never read
        assertThat(of(ranked, LIQUID).read()).isTrue();
        assertThat(of(ranked, LIQUID).netPerP1()).isNull();
        assertThat(of(ranked, ASSEMBLY).read()).isFalse();
        assertThat(of(ranked, ASSEMBLY).unitsPerDay()).isNull();
    }

    @Test
    void aProductNoOnePlanetHasTheResourcesForGoesThroughAFactory() {
        store(ASSEMBLY, "100000", "100000");

        var assembly = of(rank(), ASSEMBLY);
        var alloy = of(rank(), ALLOY);

        assertThat(assembly.needsFactory()).isTrue();
        assertThat(assembly.tier()).isEqualTo(3);
        // 95,125 less 3,000 tax and 3,200 for moving 320/3 units of P1
        assertThat(assembly.netPerP1().mean().doubleValue()).isCloseTo(833.671875, within(0.0001));
        assertThat(assembly.netPerP1().months()).isEqualTo(2);
        assertThat(alloy.planetKinds()).extracting(RankedProduct.PlanetKind::name).containsExactly("Test Rock");
    }

    @Test
    void aP3GoesThroughAFactoryEvenWhenOnePlanetHasItsResources() {
        store(SOLO, "100000");

        var solo = of(rank(), SOLO);

        assertThat(solo.needsFactory()).isTrue();
        // 95,125 less 3,000 tax and 1,600 for moving 160/3 units of P1
        assertThat(solo.netPerP1().mean().doubleValue()).isCloseTo(1697.34375, within(0.0001));
    }
}
