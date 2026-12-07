package com.eveassist.industry.internal.analysis.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.esi.PublicContract;
import com.eveassist.esi.PublicContractItem;
import com.eveassist.industry.AnalysisId;
import com.eveassist.industry.ProjectItemOffer;
import com.eveassist.industry.internal.analysis.domain.AnalysisSettings;
import com.eveassist.industry.internal.costing.domain.PartsMode;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.application.StartProjectFromItemsCommand;
import com.eveassist.industry.internal.project.application.ProjectEntry;
import com.eveassist.industry.internal.project.costing.application.ProjectCostings;
import com.eveassist.market.MarketService;
import com.eveassist.market.internal.MarketPriceRepository;
import com.eveassist.market.internal.SnapshotPrice;
import com.eveassist.market.internal.TradeHub;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * What a project holds when it is started from marked Tech II ships that need a Tech II component the analysis bought for one and built
 * for the other (documentation/requirements/market-analysis.md, Build or buy carried over). The test SDE's ships A and B, and the
 * component C they both need, are all invented from the drone's blueprint. The two choices come from two analyses, one that buys parts
 * and one that builds them, because a part's choice is made for the whole item and these are the choices the offers carry.
 */
class AnalysisToProjectIT extends IntegrationTest {

    private static final TypeId SHIP_A = new TypeId(1031);
    private static final TypeId SHIP_B = new TypeId(1032);
    private static final TypeId PART_C = new TypeId(1033);
    private static final TypeId DRONE_BLUEPRINT = new TypeId(2022);
    private static final TypeId DATACORE = new TypeId(4001);
    private static final TypeId OTHER_DATACORE = new TypeId(4002);

    @Autowired
    AnalysisEditing editing;

    @Autowired
    AnalysisQueries queries;

    @Autowired
    AnalysisRuns runs;

    @Autowired
    ProjectEntry entry;

    @Autowired
    ProjectRepository projects;

    @Autowired
    ProjectCostings costings;

    @Autowired
    MarketPriceRepository snapshot;

    @Autowired
    MarketService market;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void prices() {
        for (var table : new String[] {"market_history", "market_history_fetch", "bpc_price_last"}) {
            jdbc.sql("DELETE FROM " + table + " WHERE region_id = :region").param("region", TradeHub.JITA.regionId()).update();
        }
        var prices = new HashMap<TypeId, SnapshotPrice>();
        prices.put(TRITANIUM, price("5"));
        prices.put(SHIP_A, price("1000000"));
        prices.put(SHIP_B, price("1000000"));
        // dearer to buy than to build, so that the analysis that is allowed to choose would build it; the two analyses are told
        prices.put(PART_C, price("5000"));
        prices.put(DATACORE, price("100"));
        prices.put(OTHER_DATACORE, price("50"));
        snapshot.replace(TradeHub.JITA.regionId(), prices, Instant.parse("2026-12-06T12:00:00Z"));
        // the project asks for its own prices, from the same market
        esi.sell(34, "5");
        esi.sell(1031, "1000000");
        esi.sell(1032, "1000000");
        esi.sell(1033, "5000");
        esi.sell(4001, "100");
        esi.sell(4002, "50");
        // the drone's blueprint, which no NPC sells, is what every one of them is invented from: a copy from contracts
        esi.contract(new PublicContract(9_700_301, "item_exchange", new BigDecimal("50"), 5, Instant.now().minusSeconds(60),
                Instant.now().plusSeconds(86400), 60003760L, 0.01),
                List.of(new PublicContractItem(1, DRONE_BLUEPRINT.value(), 1, true, true, 0, 0, 5)));
        market.refreshContracts(100);
    }

    private static SnapshotPrice price(String both) {
        return new SnapshotPrice(new BigDecimal(both), new BigDecimal(both));
    }

    /** An analysis of the ships' branch with parts bought or built, run, with one ship marked, and what a project is offered from it. */
    private ProjectItemOffer offerFrom(com.eveassist.identity.Viewer owner, String name, PartsMode parts, TypeId ship) {
        var id = editing.create(owner, name, Set.of(6));
        setParts(owner, id, parts);
        runs.run(owner, id);
        editing.mark(owner, id, ship.value(), true);
        return queries.offersFromMarked(owner, id).getFirst();
    }

    private void setParts(com.eveassist.identity.Viewer viewer, AnalysisId id, PartsMode mode) {
        var current = queries.get(viewer, id).analysis();
        var was = current.settings();
        editing.configure(viewer, id, current.version(), new AnalysisSettings(was.facility(), was.researchFacility(), was.builder(),
                was.haulingPerCubicMeter(), was.materialPrice(), mode, was.selling(), was.fees()), current.branches());
    }

    @Test
    void aComponentBoughtForOneShipAndBuiltForTheOtherIsBuiltInTheProjectFromInventedCopies() {
        var owner = viewerFor(newSub());
        var forA = offerFrom(owner, "Buys", PartsMode.BUY, SHIP_A);
        var forB = offerFrom(owner, "Builds", PartsMode.BUILD, SHIP_B);

        // what the analyses decided, as the offers carry it
        assertThat(forA.boughtParts()).as("A's analysis bought the component").contains(PART_C);
        assertThat(forB.builtParts()).as("B's analysis built it").contains(PART_C);
        assertThat(forB.terms()).as("it was built from invented copies, which the project's invention settings decide")
                .doesNotContainKey(PART_C);

        var started = entry.startFromItemsAndCost(owner, new StartProjectFromItemsCommand("Mixed", List.of(forA, forB)));

        var project = projects.find(owner, started.project()).orElseThrow();
        assertThat(project.boughtParts()).as("bought for A only, so built for both").doesNotContain(PART_C);
        assertThat(project.items()).as("no terms of its own: the ships and the component are all invented").doesNotContainKey(PART_C);

        var result = costings.cost(owner, started.project());
        assertThat(result.invented()).as("the component is built from invented copies, for both ships")
                .containsKeys(PART_C, SHIP_A, SHIP_B);
        assertThat(result.cost().jobs()).extracting(job -> job.job().product()).contains(PART_C);
        assertThat(result.cost().bought()).as("nothing bought of the component").noneMatch(item -> item.type().equals(PART_C));
    }
}
