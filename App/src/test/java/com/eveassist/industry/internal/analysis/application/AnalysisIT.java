package com.eveassist.industry.internal.analysis.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.AccountDataSource;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.AnalysisId;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.analysis.domain.AnalysisSettings;
import com.eveassist.industry.internal.analysis.domain.Fees;
import com.eveassist.industry.internal.analysis.domain.ItemWarning;
import com.eveassist.industry.internal.analysis.domain.ResultFilters;
import com.eveassist.esi.MarketHistoryDay;
import com.eveassist.esi.PublicContract;
import com.eveassist.esi.PublicContractItem;
import com.eveassist.market.MarketService;
import com.eveassist.market.internal.MarketHistoryRepository;
import com.eveassist.industry.internal.analysis.domain.SellingBasis;
import com.eveassist.industry.internal.costing.domain.PartsMode;
import com.eveassist.industry.internal.costing.domain.SplitPolicy;
import com.eveassist.industry.internal.facility.application.FacilityNotFoundException;
import com.eveassist.industry.internal.project.defaults.application.ProjectDefaults;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.industry.internal.project.domain.ProjectBuilder;
import com.eveassist.industry.internal.project.domain.ProjectConfig;
import com.eveassist.industry.internal.project.domain.ProjectSettings;
import com.eveassist.market.AdjustedPriceService;
import com.eveassist.market.internal.MarketPriceRepository;
import com.eveassist.market.SellDepth;
import com.eveassist.market.internal.SnapshotPrice;
import com.eveassist.market.internal.TradeHub;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** The analyses' use cases against the database and the test SDE, whose branch 2 holds the hauler and the component. */
class AnalysisIT extends IntegrationTest {

    private static final TypeId NANITE = new TypeId(11442);
    private static final TypeId MINERAL = PILOTS_MINERAL;
    private static final TypeId DRONE = new TypeId(1022);
    private static final TypeId DRONE_BLUEPRINT = new TypeId(2022);
    private static final TypeId FREIGHTER = new TypeId(1020);
    private static final TypeId TEST_SCIENCE = new TypeId(4001);
    private static final TypeId OTHER_SCIENCE = new TypeId(4002);
    private static final TypeId POLARIZED = new TypeId(34272);
    private static final TypeId POLARIZED_BLUEPRINT = new TypeId(34273);
    private static final Instant PRICED_AT = Instant.parse("2026-11-29T12:00:00Z");

    @Autowired
    AnalysisEditing editing;

    @Autowired
    AnalysisQueries queries;

    @Autowired
    AnalysisRuns runs;

    @Autowired
    ProjectDefaults defaults;

    @Autowired
    MarketPriceRepository snapshot;

    @Autowired
    MarketHistoryRepository history;

    @Autowired
    MarketService market;

    @Autowired
    List<AccountDataSource> accountData;

    @Autowired
    JdbcClient jdbc;

    @MockitoSpyBean
    AdjustedPriceService adjustedPrices;

    private final Map<TypeId, SnapshotPrice> prices = new HashMap<>();

    /** The Jita snapshot and The Forge's history are shared, and these tests set what they need of them. */
    @BeforeEach
    void jitaPrices() {
        for (var table : new String[] {"market_history", "market_history_fetch", "bpc_price_last"}) {
            jdbc.sql("DELETE FROM " + table + " WHERE region_id = :region").param("region", TradeHub.JITA.regionId()).update();
        }
        prices.clear();
        price(TRITANIUM, "5", "4");
        price(MINERAL, "10", "8");
        price(COMPONENT, "200", "150");
        price(HAULER, "5000", "4000");
        store();
    }

    private void price(TypeId type, String sell, String buy) {
        prices.put(type, new SnapshotPrice(new BigDecimal(sell), new BigDecimal(buy)));
    }

    private void store() {
        snapshot.replace(TradeHub.JITA.regionId(), prices, PRICED_AT);
    }

    private Viewer owner() {
        return viewerFor(newSub());
    }

    private FacilityId facilityOf(Viewer viewer) {
        var id = UUID.randomUUID();
        jdbc.sql("WITH f AS (INSERT INTO facility (public_id, owner_account_id, name) VALUES (:id, :owner, 'Azbel') RETURNING id), s AS (INSERT INTO facility_service (facility_id, service) SELECT id, 'manufacturing_plant' FROM f) "
                + "INSERT INTO facility_index (facility_id, activity, index_percent) SELECT id, 'manufacturing', 0 FROM f")
                .param("id", id).param("owner", viewer.accountId().value()).update();
        return new FacilityId(id);
    }

    /**
     * Every value differs from what a new analysis starts with, so that one that is not stored shows up. The facility is
     * the research facility too.
     */
    private static AnalysisSettings chosen(FacilityId facility) {
        return new AnalysisSettings(facility, facility, new ProjectBuilder(5, 4, new BigDecimal("4"), Map.of(NANITE, 3)),
                new BigDecimal("300"), PriceSide.SPLIT, PartsMode.BUY, SellingBasis.BUY_ORDER,
                new Fees(new BigDecimal("3.6"), new BigDecimal("1.25"), new BigDecimal("2500")));
    }

    private static void assertSame(AnalysisSettings actual, AnalysisSettings expected) {
        assertThat(actual).usingRecursiveComparison().withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(expected);
    }

    private AnalysisSettings settingsOf(Viewer viewer, AnalysisId id) {
        return queries.get(viewer, id).analysis().settings();
    }

    private AnalysisRow row(Viewer viewer, AnalysisId id, TypeId type) {
        return queries.rows(viewer, id).stream().filter(row -> row.typeId() == type.value()).findFirst().orElseThrow();
    }

    private void parts(Viewer viewer, AnalysisId id, PartsMode mode) {
        var current = queries.get(viewer, id).analysis();
        var was = current.settings();
        editing.configure(viewer, id, current.version(), new AnalysisSettings(was.facility(), was.researchFacility(), was.builder(),
                was.haulingPerCubicMeter(), was.materialPrice(), mode, was.selling(), was.fees()),
                current.branches());
    }

    private static void is(BigDecimal actual, String expected) {
        assertThat(actual).isEqualByComparingTo(expected);
    }

    @Test
    void aNewAnalysisCopiesTheProjectDefaultsAndLaterChangesOfThemDoNotReachIt() {
        var owner = owner();
        var facility = facilityOf(owner);
        defaults.save(owner, new ProjectConfig(new ProjectSettings(new BigDecimal("500000"), new BigDecimal("300"),
                BigDecimal.TEN, ProjectSettings.QuoteMode.MARGIN, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ONE),
                PriceSide.SPLIT, SplitPolicy.LEAST_COST, facility,
                new ProjectBuilder(5, 4, new BigDecimal("4"), Map.of(NANITE, 3)), null, null));

        var id = editing.create(owner, "  Frigates  ", Set.of(2, 4));
        defaults.reset(owner);

        var analysis = queries.get(owner, id);
        assertThat(analysis.analysis().name()).isEqualTo("Frigates");
        assertThat(analysis.analysis().branches()).containsExactlyInAnyOrder(2, 4);
        assertThat(analysis.lastRun()).isNull();
        assertThat(analysis.resultOutOfDate()).isFalse();
        assertSame(analysis.analysis().settings(), new AnalysisSettings(facility,
                new ProjectBuilder(5, 4, new BigDecimal("4"), Map.of(NANITE, 3)), new BigDecimal("300"), PriceSide.SPLIT,
                PartsMode.CHEAPEST, SellingBasis.SELL_ORDER,
                new Fees(new BigDecimal("3.375"), new BigDecimal("1.5"), BigDecimal.ZERO)));
    }

    @Test
    void aNewAnalysisCopiesTheDefaultResearchFacility() {
        var owner = owner();
        var research = facilityOf(owner);
        defaults.save(owner, ProjectConfig.defaults(), research);

        var id = editing.create(owner, "Modules", Set.of(2));
        defaults.save(owner, ProjectConfig.defaults(), null);

        assertThat(settingsOf(owner, id).researchFacility()).isEqualTo(research);
        assertThat(settingsOf(owner, editing.create(owner, "Later", Set.of(2))).researchFacility()).isNull();
    }

    @Test
    void deletingOrChangingTheResearchFacilityOfARunMakesTheResultOutOfDate() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        var research = facilityOf(owner);
        var was = settingsOf(owner, id);
        editing.configure(owner, id, 0, new AnalysisSettings(null, research, was.builder(), was.haulingPerCubicMeter(),
                was.materialPrice(), was.parts(), was.selling(), was.fees()), Set.of(2));
        runs.run(owner, id);
        assertThat(queries.get(owner, id).resultOutOfDate()).isFalse();

        jdbc.sql("UPDATE facility SET updated_at = clock_timestamp() + interval '1 second' WHERE public_id = :id")
                .param("id", research.value()).update();
        assertThat(queries.get(owner, id).resultOutOfDate()).isTrue();

        // the change is in the past again, and a new run takes it in
        jdbc.sql("UPDATE facility SET updated_at = clock_timestamp() - interval '1 hour' WHERE public_id = :id")
                .param("id", research.value()).update();
        runs.run(owner, id);
        assertThat(queries.get(owner, id).resultOutOfDate()).isFalse();
        jdbc.sql("DELETE FROM facility WHERE public_id = :id").param("id", research.value()).update();
        assertThat(settingsOf(owner, id).researchFacility()).isNull();
        assertThat(queries.get(owner, id).resultOutOfDate()).isTrue();
    }

    @Test
    void anAnalysisNeedsANameOfAtMostAHundredCharacters() {
        var owner = owner();

        for (var name : new String[] {null, "", "   ", "x".repeat(101)}) {
            assertThatThrownBy(() -> editing.create(owner, name, Set.of())).isInstanceOf(InvalidAnalysisNameException.class);
        }
        var id = editing.create(owner, "x".repeat(100), Set.of());
        assertThatThrownBy(() -> editing.rename(owner, id, " ")).isInstanceOf(InvalidAnalysisNameException.class);
        editing.rename(owner, id, "Ammunition");

        assertThat(queries.list(owner)).singleElement()
                .satisfies(listed -> assertThat(listed.analysis().name()).isEqualTo("Ammunition"));
        assertThat(queries.get(owner, id).analysis().version()).isZero();
    }

    @Test
    void configuringStoresEverySettingAndRaisesTheVersionAndRefusesAStaleOne() {
        var owner = owner();
        var id = editing.create(owner, "Parts", Set.of(2));
        var settings = chosen(facilityOf(owner));

        editing.configure(owner, id, 0, settings, Set.of(1, 3));

        var analysis = queries.get(owner, id).analysis();
        assertSame(analysis.settings(), settings);
        assertThat(analysis.branches()).containsExactlyInAnyOrder(1, 3);
        assertThat(analysis.version()).isEqualTo(1);
        assertThatThrownBy(() -> editing.configure(owner, id, 0, settings, Set.of()))
                .isInstanceOf(AnalysisChangedException.class);
        assertThat(queries.get(owner, id).analysis().branches()).containsExactlyInAnyOrder(1, 3);
    }

    @Test
    void anAnalysisCanBeStoredWithNoFeesAtAll() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        var was = settingsOf(owner, id);

        editing.configure(owner, id, 0, new AnalysisSettings(null, was.builder(), was.haulingPerCubicMeter(),
                was.materialPrice(), was.parts(), SellingBasis.NONE, SellingBasis.NONE.startingFees()), Set.of(2));
        runs.run(owner, id);

        assertThat(settingsOf(owner, id).selling()).isEqualTo(SellingBasis.NONE);
        is(row(owner, id, HAULER).profitPerUnit(), "4388");
    }

    @Test
    void anotherAccountsAnalysisAndFacilityAreAsIfTheyDidNotExist() {
        var owner = owner();
        var other = owner();
        var id = editing.create(owner, "Mine", Set.of(2));
        runs.run(owner, id);
        var theirs = facilityOf(other);

        assertThat(queries.list(other)).isEmpty();
        assertThatThrownBy(() -> queries.get(other, id)).isInstanceOf(AnalysisNotFoundException.class);
        assertThatThrownBy(() -> queries.rows(other, id)).isInstanceOf(AnalysisNotFoundException.class);
        assertThatThrownBy(() -> queries.breakdown(other, id, HAULER.value())).isInstanceOf(AnalysisNotFoundException.class);
        assertThatThrownBy(() -> editing.rename(other, id, "Theirs")).isInstanceOf(AnalysisNotFoundException.class);
        assertThatThrownBy(() -> editing.configure(other, id, 0, chosen(theirs), Set.of()))
                .isInstanceOf(AnalysisNotFoundException.class);
        assertThatThrownBy(() -> editing.delete(other, id)).isInstanceOf(AnalysisNotFoundException.class);
        assertThatThrownBy(() -> editing.filter(other, id, ResultFilters.DEFAULTS)).isInstanceOf(AnalysisNotFoundException.class);
        assertThatThrownBy(() -> queries.result(other, id)).isInstanceOf(AnalysisNotFoundException.class);
        assertThatThrownBy(() -> runs.run(other, id)).isInstanceOf(AnalysisNotFoundException.class);
        assertThatThrownBy(() -> editing.configure(owner, id, 0, chosen(theirs), Set.of()))
                .isInstanceOf(FacilityNotFoundException.class);
        // nor as the research facility alone
        var was = settingsOf(owner, id);
        assertThatThrownBy(() -> editing.configure(owner, id, 0, new AnalysisSettings(null, theirs, was.builder(),
                was.haulingPerCubicMeter(), was.materialPrice(), was.parts(), was.selling(), was.fees()), Set.of()))
                .isInstanceOf(FacilityNotFoundException.class);
        assertThat(queries.get(owner, id).analysis().name()).isEqualTo("Mine");
        assertThat(queries.rows(owner, id)).hasSize(2);
    }

    @Test
    void aRunRanksTheChosenBranchesByMarginWithTheCheapestParts() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));

        assertThat(runs.run(owner, id)).isEqualTo(2);

        var rows = queries.rows(owner, id);
        assertThat(rows).extracting(AnalysisRow::typeId).containsExactly(HAULER.value(), COMPONENT.value());
        // 10 haulers use 900 tritanium and 18 components, built from 162 tritanium and 81 of the mineral
        var hauler = rows.getFirst();
        assertThat(hauler.name()).isEqualTo("Test Hauler");
        assertThat(hauler.units()).isEqualTo(10);
        is(hauler.costPerUnit(), "612");
        is(hauler.salePrice(), "5000");
        // a sell order's starting fees take 4.875%: 4,756.25 less 612
        is(hauler.profitPerUnit(), "4144.25");
        is(hauler.marginPercent(), "82.885");
        assertThat(hauler.warnings()).extracting(AnalysisRow.Warning::kind).contains(ItemWarning.Kind.NO_FACILITY);
        // 10 components use 90 tritanium and 45 of the mineral
        is(rows.get(1).costPerUnit(), "90");
        is(rows.get(1).marginPercent(), "50.125");

        var breakdown = queries.breakdown(owner, id, HAULER.value());
        assertThat(breakdown.bought()).extracting(AnalysisBreakdownV1.Bought::typeId, AnalysisBreakdownV1.Bought::quantity)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(TRITANIUM.value(), 1062L),
                        org.assertj.core.groups.Tuple.tuple(MINERAL.value(), 81L));
        assertThat(breakdown.built()).extracting(AnalysisBreakdownV1.Built::typeId, AnalysisBreakdownV1.Built::me)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(HAULER.value(), 10),
                        org.assertj.core.groups.Tuple.tuple(COMPONENT.value(), 10));
        is(breakdown.salePrice(), "5000");
        is(breakdown.feePercent(), "4.875");
        assertThat(breakdown.lines()).anySatisfy(line -> {
            assertThat(line.component()).isEqualTo("MATERIALS");
            is(line.amount(), "6120");
        });
        assertThatThrownBy(() -> queries.breakdown(owner, id, TRITANIUM.value())).isInstanceOf(AnalysisNotFoundException.class);

        var run = queries.get(owner, id).lastRun();
        assertThat(run.pricesAsOf()).isEqualTo(PRICED_AT);
        assertThat(run.version()).isZero();
        assertThat(run.withFacility()).isFalse();
    }

    @Autowired
    com.eveassist.industry.internal.facility.application.FacilityEditing facilityEditing;

    /** A Raitaru (the Thukker rig is medium, as the Raitaru) in low-sec with no index, no SCC and no typed bonus, so that only its rigs and services show. */
    private FacilityId raitaruWith(Viewer viewer, java.util.List<com.eveassist.sde.TypeId> rigs,
            java.util.Set<com.eveassist.industry.internal.facility.domain.FacilityService> services) {
        var zero = BigDecimal.ZERO;
        var terms = new com.eveassist.industry.internal.costing.domain.FacilityTerms(zero, zero, zero, zero, zero, zero, zero, zero);
        return facilityEditing.add(viewer, new com.eveassist.industry.internal.facility.application.FacilityValues("Low Raitaru",
                com.eveassist.industry.internal.facility.domain.StructureType.RAITARU.structure(), terms, null,
                com.eveassist.sde.SecurityBand.LOW, Map.of(), rigs, Map.of(), services));
    }

    @Test
    void aRigTheFacilityListsCountsForTheProductsItCovers() {
        var owner = owner();
        // the Thukker rig takes 3.7% x 1.9 off the materials of the component's group in low-sec; the hauler is not covered
        var facility = raitaruWith(owner, java.util.List.of(new com.eveassist.sde.TypeId(45640)),
                java.util.Set.of(com.eveassist.industry.internal.facility.domain.FacilityService.MANUFACTURING_PLANT));
        var id = editing.create(owner, "Goods", Set.of(2));
        var was = settingsOf(owner, id);
        editing.configure(owner, id, 0, new AnalysisSettings(facility, was.builder(), was.haulingPerCubicMeter(), was.materialPrice(),
                was.parts(), was.selling(), was.fees()), Set.of(2));

        runs.run(owner, id);

        // 10 runs at ME 10 and 7.03%: 100 x 0.9 x 0.9297 = 83.67, so 84 tritanium at 5, and 41.84, so 42 of the mineral at 10
        is(row(owner, id, COMPONENT).costPerUnit(), "84");
        assertThat(row(owner, id, COMPONENT).warnings()).extracting(AnalysisRow.Warning::kind)
                .doesNotContain(ItemWarning.Kind.NOT_OFFERED, ItemWarning.Kind.MISSING_COST_INDEX);
    }

    @Test
    void aFacilityThatDoesNotBuildLeavesItsItemsWithoutACost() {
        var owner = owner();
        var facility = raitaruWith(owner, java.util.List.of(),
                java.util.Set.of(com.eveassist.industry.internal.facility.domain.FacilityService.RESEARCH_LAB));
        var id = editing.create(owner, "Goods", Set.of(2));
        var was = settingsOf(owner, id);
        editing.configure(owner, id, 0, new AnalysisSettings(facility, was.builder(), was.haulingPerCubicMeter(), was.materialPrice(),
                was.parts(), was.selling(), was.fees()), Set.of(2));

        runs.run(owner, id);

        var component = row(owner, id, COMPONENT);
        assertThat(component.costPerUnit()).isNull();
        assertThat(component.marginPercent()).isNull();
        assertThat(component.warnings()).extracting(AnalysisRow.Warning::kind).contains(ItemWarning.Kind.NOT_OFFERED);
    }

    @Test
    void theSellingAndMaterialSidesComeFromTheSnapshotAndTheNewRunReplacesTheResult() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        runs.run(owner, id);
        var was = settingsOf(owner, id);

        editing.configure(owner, id, 0, new AnalysisSettings(null, was.builder(), BigDecimal.ZERO, PriceSide.BUY, PartsMode.BUY,
                SellingBasis.BUY_ORDER, new Fees(BigDecimal.ONE, BigDecimal.TEN, BigDecimal.ZERO)), Set.of(2));
        assertThat(queries.get(owner, id).resultOutOfDate()).isTrue();
        runs.run(owner, id);

        // bought at the buy side: 18 components at 150 and 900 tritanium at 4, over 10. Sold at 4,000 less the 11% typed
        is(row(owner, id, HAULER).costPerUnit(), "630");
        is(row(owner, id, HAULER).salePrice(), "4000");
        is(row(owner, id, HAULER).profitPerUnit(), "2930");
        assertThat(queries.rows(owner, id)).hasSize(2);
        assertThat(queries.get(owner, id).resultOutOfDate()).isFalse();

        // the two sides are apart: still bought at the buy side, now sold by contract at the split of 5,000 and 4,000
        editing.configure(owner, id, 1, new AnalysisSettings(null, was.builder(), BigDecimal.ZERO, PriceSide.BUY, PartsMode.BUY,
                SellingBasis.CONTRACT, new Fees(BigDecimal.ONE, BigDecimal.TEN, new BigDecimal("10000"))), Set.of(2));
        runs.run(owner, id);

        is(row(owner, id, HAULER).costPerUnit(), "630");
        is(row(owner, id, HAULER).salePrice(), "4500");
        // 4,500 less 11% is 4,005, less 1,000 a unit of the flat fee, less 630
        is(row(owner, id, HAULER).profitPerUnit(), "2375");
        is(queries.breakdown(owner, id, HAULER.value()).flatFee(), "10000");
    }

    @Test
    void anItemWithNoMarginIsListedLastAndNamesWhatHasNoPrice() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        prices.remove(MINERAL);
        store();

        runs.run(owner, id);

        // the hauler can still buy its components; the component itself cannot be priced
        assertThat(queries.rows(owner, id)).extracting(AnalysisRow::typeId)
                .containsExactly(HAULER.value(), COMPONENT.value());
        var component = row(owner, id, COMPONENT);
        assertThat(component.marginPercent()).isNull();
        assertThat(component.costPerUnit()).isNull();
        assertThat(component.warnings()).anySatisfy(warning -> {
            assertThat(warning.kind()).isEqualTo(ItemWarning.Kind.UNPRICED_MATERIAL);
            assertThat(warning.name()).isEqualTo("Pilot's Mineral");
        });
    }

    @Test
    void anInventedProductIsRankedFromCopiesInventedFromItsCheapestSource() {
        var owner = owner();
        // branch 4 holds a tech II freighter whose blueprint is invented, a silo that needs itself and a level one drone
        var id = editing.create(owner, "Others", Set.of(4));
        price(FREIGHTER, "100000", "100000");
        price(TEST_SCIENCE, "100", "100");
        price(OTHER_SCIENCE, "50", "50");
        store();

        assertThat(runs.run(owner, id)).isEqualTo(2);

        // from the hauler's blueprint, which NPCs sell: 8 datacores, 800, at 25% x 1.4583 = 36.46% for 3 runs is 731.43
        // a run; the drone's, which no NPC sells and no contract offers, is no source. One run of 5 tritanium at 5 is 25
        var freighter = row(owner, id, FREIGHTER);
        assertThat(freighter.costPerUnit()).isCloseTo(new BigDecimal("756.43"), org.assertj.core.data.Offset.offset(new BigDecimal("0.5")));
        assertThat(freighter.unobtainable()).isFalse();
        assertThat(freighter.warnings()).extracting(AnalysisRow.Warning::kind)
                .contains(ItemWarning.Kind.NO_RESEARCH_FACILITY)
                .doesNotContain(ItemWarning.Kind.CONTRACT_BLUEPRINT);

        // the copy kept, and the time to invent it, which a level one item has none of
        assertThat(queries.breakdown(owner, id, FREIGHTER.value()).invented()).singleElement().satisfies(copy -> {
            assertThat(copy.sourceName()).isEqualTo("Test Hauler");
            assertThat(copy.decryptorTypeId()).isNull();
            assertThat(copy.runs()).isEqualTo(3);
            assertThat(copy.techOneCopyBought()).isFalse();
            // 1 run from 3-run copies at 36.46%: 0.914 attempts
            assertThat(copy.attempts()).isCloseTo(new BigDecimal("0.9143"), org.assertj.core.data.Offset.offset(new BigDecimal("0.0001")));
        });
        assertThat(freighter.inventionSeconds()).isPositive();
        assertThat(row(owner, id, DRONE).inventionSeconds()).isNull();
        assertThat(queries.breakdown(owner, id, DRONE.value()).invented()).isEmpty();

        // a copy of the drone's blueprint at 10 a run: 300 of datacores and 10, at 43.75% for 1 run, is 708.57 a run
        contracts(new PublicContract(9_700_101, "item_exchange", new BigDecimal("50"), 5, Instant.now().minusSeconds(60),
                Instant.now().plusSeconds(86400), 60003760L, 0.01));
        runs.run(owner, id);

        var fromContract = row(owner, id, FREIGHTER);
        assertThat(fromContract.costPerUnit()).isCloseTo(new BigDecimal("733.57"), org.assertj.core.data.Offset.offset(new BigDecimal("0.5")));
        assertThat(fromContract.warnings()).contains(new AnalysisRow.Warning(ItemWarning.Kind.CONTRACT_BLUEPRINT, DRONE.value(), "Zeta Drone"));
        assertThat(queries.breakdown(owner, id, FREIGHTER.value()).invented()).singleElement()
                .satisfies(copy -> assertThat(copy.techOneCopyBought()).isTrue());

        // a breakdown stored before invented copies were kept reads as having none
        jdbc.sql("UPDATE analysis_result SET breakdown = breakdown - 'invented' WHERE type_id = :type AND analysis_id = "
                        + "(SELECT id FROM analysis WHERE public_id = :id)").param("type", FREIGHTER.value()).param("id", id.value()).update();
        assertThat(queries.breakdown(owner, id, FREIGHTER.value()).invented()).isEmpty();
    }

    private void contracts(PublicContract... offered) {
        contractsFor(DRONE_BLUEPRINT, offered);
    }

    /** Each contract offers a copy of the blueprint: 5 runs at ME 0 and TE 0. */
    private void contractsFor(TypeId blueprint, PublicContract... offered) {
        for (var contract : offered) {
            esi.contract(contract, List.of(new PublicContractItem(1, blueprint.value(), 1, true, true, 0, 0, 5)));
        }
        market.refreshContracts(100);
    }

    @Test
    void aPolarizedWeaponIsRankedAndChargedForItsBlueprintFromContracts() {
        var owner = owner();
        // branch 5 holds the Polarized weapon, a Tech II item whose blueprint cannot be invented
        var id = editing.create(owner, "Sleeper", Set.of(5));
        price(POLARIZED, "1000", "900");
        store();
        contractsFor(POLARIZED_BLUEPRINT, new PublicContract(9_700_101, "item_exchange", new BigDecimal("1000"), 5,
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(86400), 60003760L, 0.01));

        runs.run(owner, id);

        // 200 a run. 10 runs at ME 0 use 100 tritanium at 5, and the copy costs 2,000: 250 a weapon
        var weapon = row(owner, id, POLARIZED);
        is(weapon.costPerUnit(), "250");
        assertThat(weapon.unobtainable()).isFalse();
        assertThat(weapon.warnings()).extracting(AnalysisRow.Warning::kind).contains(ItemWarning.Kind.CONTRACT_BLUEPRINT);
    }

    /** Documentation/requirements/market-analysis.md, Marking items: a project is costed with the terms the analysis used. */
    @Test
    void aMarkedItemIsOfferedWithTheBlueprintTermsTheAnalysisCostedItAt() {
        var owner = owner();
        var id = editing.create(owner, "Sleeper", Set.of(5));
        price(POLARIZED, "1000", "900");
        store();
        contractsFor(POLARIZED_BLUEPRINT, new PublicContract(9_700_103, "item_exchange", new BigDecimal("1000"), 5,
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(86400), 60003760L, 0.01));
        runs.run(owner, id);
        editing.mark(owner, id, POLARIZED.value(), true);

        var terms = queries.offersFromMarked(owner, id).getFirst().terms();

        // a copy from contracts at 1,000 for 5 runs is costed at ME 0 and TE 0, 200 a run; a project would have said ME 10, TE 20, 0
        assertThat(terms).containsOnlyKeys(POLARIZED);
        assertThat(terms.get(POLARIZED).me()).isZero();
        assertThat(terms.get(POLARIZED).te()).isZero();
        assertThat(terms.get(POLARIZED).blueprintCostPerRun()).isEqualByComparingTo("200");

        // a result stored before the blueprint cost was kept has nothing to take it from, and the project's defaults stand
        jdbc.sql("UPDATE analysis_result SET breakdown = jsonb_set(breakdown, '{built}', "
                + "(SELECT jsonb_agg(item - 'blueprintCostPerRun') FROM jsonb_array_elements(breakdown -> 'built') item)) "
                + "WHERE analysis_id = (SELECT id FROM analysis WHERE public_id = :id)").param("id", id.value()).update();
        assertThat(queries.offersFromMarked(owner, id).getFirst().terms()).isEmpty();
    }

    @Test
    void aPolarizedWeaponNoContractOffersIsListedWithoutAMarginAndNotAsUnobtainable() {
        var owner = owner();
        var id = editing.create(owner, "Sleeper", Set.of(5));
        price(POLARIZED, "1000", "900");
        store();
        contractsFor(POLARIZED_BLUEPRINT);

        runs.run(owner, id);

        var weapon = row(owner, id, POLARIZED);
        assertThat(weapon.unobtainable()).isFalse();
        assertThat(weapon.marginPercent()).isNull();
        assertThat(weapon.costPerUnit()).isNull();
        assertThat(weapon.warnings()).extracting(AnalysisRow.Warning::kind).contains(ItemWarning.Kind.UNPRICED_BLUEPRINT);
        // listed, as an item without a margin is at first
        assertThat(queries.result(owner, id).rows()).extracting(AnalysisRow::typeId).containsExactly(POLARIZED.value());
        assertThat(queries.result(owner, id).unobtainable()).isZero();
    }

    @Test
    void aPolarizedWeaponNoContractOffersNowIsChargedAtTheLastPriceFoundAndSaysWhen() {
        var owner = owner();
        var id = editing.create(owner, "Sleeper", Set.of(5));
        price(POLARIZED, "1000", "900");
        store();
        contractsFor(POLARIZED_BLUEPRINT, new PublicContract(9_700_102, "item_exchange", new BigDecimal("1000"), 5,
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(86400), 60003760L, 0.01));
        var found = market.lastBpcPrices(List.of(POLARIZED_BLUEPRINT), 0, 0).get(POLARIZED_BLUEPRINT).asOf();
        esi.withdrawContracts();
        market.refreshContracts(100);

        runs.run(owner, id);

        // as when the contract was there: 200 a run, so 250 a weapon
        var weapon = row(owner, id, POLARIZED);
        is(weapon.costPerUnit(), "250");
        assertThat(weapon.warnings()).extracting(AnalysisRow.Warning::kind)
                .contains(ItemWarning.Kind.CONTRACT_BLUEPRINT, ItemWarning.Kind.EARLIER_CONTRACT_PRICE)
                .doesNotContain(ItemWarning.Kind.UNPRICED_BLUEPRINT);
        assertThat(queries.breakdown(owner, id, POLARIZED.value()).built())
                .extracting(AnalysisBreakdownV1.Built::me, AnalysisBreakdownV1.Built::earlierPriceFrom)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(0, found));
    }

    @Test
    void anotherBlueprintNoContractOffersNowIsStillUnobtainableWhateverItsLastPrice() {
        var owner = owner();
        var id = editing.create(owner, "Drones", Set.of(4));
        price(DRONE, "1000", "900");
        store();
        contracts(new PublicContract(9_700_103, "item_exchange", new BigDecimal("1000"), 5, Instant.now().minusSeconds(60),
                Instant.now().plusSeconds(86400), 60003760L, 0.01));
        esi.withdrawContracts();
        market.refreshContracts(100);

        runs.run(owner, id);

        assertThat(market.lastBpcPrices(List.of(DRONE_BLUEPRINT), 0, 0)).containsKey(DRONE_BLUEPRINT);
        assertThat(row(owner, id, DRONE).unobtainable()).isTrue();
    }

    @Test
    void aBlueprintOnlyContractsOfferIsChargedFromThemAtNoEfficiency() {
        var owner = owner();
        var id = editing.create(owner, "Drones", Set.of(4));
        price(DRONE, "1000", "900");
        store();
        contracts(new PublicContract(9_700_001, "item_exchange", new BigDecimal("1000"), 5, Instant.now().minusSeconds(60),
                Instant.now().plusSeconds(86400), 60003760L, 0.01));

        runs.run(owner, id);

        // 200 a run. 10 runs at ME 0 use 100 tritanium at 5, and the copy costs 2,000: 250 a drone
        var drone = row(owner, id, DRONE);
        is(drone.costPerUnit(), "250");
        assertThat(drone.unobtainable()).isFalse();
        assertThat(drone.warnings()).extracting(AnalysisRow.Warning::kind).contains(ItemWarning.Kind.CONTRACT_BLUEPRINT);
        assertThat(queries.breakdown(owner, id, DRONE.value()).built())
                .extracting(AnalysisBreakdownV1.Built::me, AnalysisBreakdownV1.Built::te)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(0, 0));
    }

    @Test
    void aBlueprintNeitherNpcsNorContractsOfferIsMarkedAndHiddenUntilAsked() {
        var owner = owner();
        var id = editing.create(owner, "Drones", Set.of(4));
        price(DRONE, "1000", "900");
        store();
        contracts();

        runs.run(owner, id);

        assertThat(row(owner, id, DRONE).unobtainable()).isTrue();
        // the invented freighter beside it has no sale price here: it is listed, without a margin
        assertThat(queries.result(owner, id).rows()).extracting(AnalysisRow::typeId).containsExactly(FREIGHTER.value());
        assertThat(queries.result(owner, id).unobtainable()).isEqualTo(1);

        editing.filter(owner, id, new ResultFilters(10, new BigDecimal("10000000"), true, true));

        assertThat(queries.result(owner, id).rows()).extracting(AnalysisRow::typeId).contains(DRONE.value());
    }

    private void traded(TypeId type, String average, long volume, int days) {
        var latest = LocalDate.parse("2026-11-28");
        history.store(TradeHub.JITA.regionId(), type, java.util.stream.IntStream.range(0, days)
                .mapToObj(back -> new MarketHistoryDay(latest.minusDays(back), new BigDecimal(average), new BigDecimal(average),
                        new BigDecimal(average), volume, 1)).toList(), List.of(), PRICED_AT);
    }

    /** Layout B of documentation/mockups/analysis-sell-depth.html, chosen by the developer on 2026-12-04. */
    @Test
    void aRunKeepsWhatTheMarketSaidOfEachSalePriceAndTheMarginAtThePricesItGives() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        // three Jita asks, the cheapest changed 3 minutes before the book was read, and 433 units elsewhere from 1,000
        snapshot.replace(TradeHub.JITA.regionId(), prices,
                Map.of(HAULER, new SellDepth(3, PRICED_AT.minusSeconds(180), new BigDecimal("1000.00"), 433L)), PRICED_AT);
        // 15 days of 100 units at 1,200
        traded(HAULER, "1200", 100, 15);

        runs.run(owner, id);

        var market = queries.breakdown(owner, id, HAULER.value()).market();
        assertThat(market.pricesAsOf()).isEqualTo(PRICED_AT);
        assertThat(market.hubSellOrders()).isEqualTo(3);
        assertThat(market.sellPriceSetAt()).isEqualTo(PRICED_AT.minusSeconds(180));
        is(market.outsideLowestSell(), "1000");
        assertThat(market.outsideUnitsBelowSell()).isEqualTo(433L);
        is(market.tradedAverage(), "1200");
        is(market.unitsPerDay(), "100");
        is(market.costPerUnit(), "612");
        is(market.marginAtSale(), "82.885");
        // fees take 4.875%: 951.25 less 612 is 339.25 of 1,000; 1,141.50 less 612 is 529.50 of 1,200
        is(market.marginAtOutsideLowest(), "33.925");
        is(market.marginAtTradedAverage(), "44.125");

        // a price stored without its depth, and an item that has not traded: the figures are there, but empty
        var component = queries.breakdown(owner, id, COMPONENT.value()).market();
        assertThat(component.pricesAsOf()).isEqualTo(PRICED_AT);
        assertThat(component.hubSellOrders()).isNull();
        assertThat(component.outsideLowestSell()).isNull();
        assertThat(component.tradedAverage()).isNull();
        assertThat(component.marginAtOutsideLowest()).isNull();
        is(component.marginAtSale(), "50.125");
    }

    @Test
    void aRunKeepsWhatEachItemTradedAndTheFiltersGoByIt() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        // 12 days of 3,000,000 units at 5: 12,000,000 ISK a day over the 15. The component has not been read
        traded(HAULER, "5.00", 3_000_000, 12);

        runs.run(owner, id);

        var hauler = row(owner, id, HAULER).traded();
        assertThat(hauler.days()).isEqualTo(12);
        is(hauler.unitsPerDay(), "2400000");
        is(hauler.iskPerDay(), "12000000");
        assertThat(row(owner, id, COMPONENT).traded()).isNull();
        assertThat(queries.result(owner, id).rows()).hasSize(2);

        editing.filter(owner, id, new ResultFilters(13, BigDecimal.ZERO, false, true));

        var listed = queries.result(owner, id);
        assertThat(listed.rows()).extracting(AnalysisRow::typeId).containsExactly(COMPONENT.value());
        assertThat(listed.belowVolume()).isEqualTo(1);
        var analysis = queries.get(owner, id);
        assertThat(analysis.analysis().version()).isZero();
        assertThat(analysis.resultOutOfDate()).isFalse();
        assertThat(analysis.analysis().filters().minDaysTraded()).isEqualTo(13);
        assertThat(queries.rows(owner, id)).hasSize(2);
    }

    @Test
    void aPriceThirtyPercentAboveWhatTradedIsWarnedAbout() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        // sold at 5,000 and 200: 1.3 times 3,846.15 is just under 5,000; 1.3 times 153.85 is just over 200
        traded(HAULER, "3846.15", 1, 15);
        traded(COMPONENT, "153.85", 1, 15);

        runs.run(owner, id);

        assertThat(row(owner, id, HAULER).warnings()).extracting(AnalysisRow.Warning::kind)
                .contains(ItemWarning.Kind.PRICE_ABOVE_TRADED);
        assertThat(row(owner, id, COMPONENT).warnings()).extracting(AnalysisRow.Warning::kind)
                .doesNotContain(ItemWarning.Kind.PRICE_ABOVE_TRADED);
    }

    @Test
    void thePriceComparedIsTheOneTheBasisSellsAt() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        // the sell price of 5,000 is above 1.3 times 3,500; the buy price of 4,000 is not
        traded(HAULER, "3500", 1, 15);
        var was = settingsOf(owner, id);
        editing.configure(owner, id, 0, new AnalysisSettings(null, was.builder(), was.haulingPerCubicMeter(),
                was.materialPrice(), was.parts(), SellingBasis.BUY_ORDER, SellingBasis.BUY_ORDER.startingFees()), Set.of(2));

        runs.run(owner, id);

        assertThat(row(owner, id, HAULER).warnings()).extracting(AnalysisRow.Warning::kind)
                .doesNotContain(ItemWarning.Kind.PRICE_ABOVE_TRADED);
    }

    @Test
    void aRunNeedsAPriceSnapshotAndStoresNothingWithoutOne() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        prices.clear();
        store();

        assertThatThrownBy(() -> runs.run(owner, id)).isInstanceOf(MarketDataNotReadyException.class);

        assertThat(queries.get(owner, id).lastRun()).isNull();
    }

    @Test
    void aRunRefreshesTheAdjustedPricesForTheInstallCostAndUsesTheStoredOnesWhenEsiCannotBeAsked() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        var facility = facilityOf(owner);
        jdbc.sql("WITH i AS (UPDATE facility_index SET index_percent = 5 WHERE activity = 'manufacturing' AND facility_id = (SELECT id FROM facility WHERE public_id = :id)) UPDATE facility SET scc_surcharge_percent = 0 WHERE public_id = :id").param("id", facility.value()).update();
        var was = settingsOf(owner, id);
        editing.configure(owner, id, 0, new AnalysisSettings(facility, was.builder(), was.haulingPerCubicMeter(),
                was.materialPrice(), was.parts(), was.selling(), was.fees()), Set.of(2));
        esi.adjustedPrice(TRITANIUM.value(), "4");

        runs.run(owner, id);

        // 5% of the item value of the hauler's job, 4,000, and of the components' job of 18 runs, 720: 236 over 10 haulers
        is(row(owner, id, HAULER).costPerUnit(), "635.6");

        esi.failPrices();
        runs.run(owner, id);

        is(row(owner, id, HAULER).costPerUnit(), "635.6");
    }

    @Test
    void anAnalysisChangedWhileItRunsKeepsNoResultAndOneThatIsRunningIsNotRunAgain() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        doAnswer(invocation -> {
            assertThatThrownBy(() -> runs.run(owner, id)).isInstanceOf(AnalysisAlreadyRunningException.class);
            parts(owner, id, PartsMode.BUY);
            return invocation.callRealMethod();
        }).when(adjustedPrices).refresh();

        assertThatThrownBy(() -> runs.run(owner, id)).isInstanceOf(AnalysisChangedException.class);

        assertThat(queries.get(owner, id).lastRun()).isNull();
        assertThat(queries.rows(owner, id)).isEmpty();
        org.mockito.Mockito.reset(adjustedPrices);
        // the failed run is no longer counted as running
        assertThat(runs.run(owner, id)).isEqualTo(2);
    }

    @Test
    void deletingTheFacilityOfARunMakesTheResultOutOfDate() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        var facility = facilityOf(owner);
        var was = settingsOf(owner, id);
        editing.configure(owner, id, 0, new AnalysisSettings(facility, was.builder(), was.haulingPerCubicMeter(),
                was.materialPrice(), was.parts(), was.selling(), was.fees()), Set.of(2));
        runs.run(owner, id);
        assertThat(queries.get(owner, id).resultOutOfDate()).isFalse();
        assertThat(row(owner, id, HAULER).warnings()).extracting(AnalysisRow.Warning::kind)
                .doesNotContain(ItemWarning.Kind.NO_FACILITY);

        jdbc.sql("DELETE FROM facility WHERE public_id = :id").param("id", facility.value()).update();

        assertThat(settingsOf(owner, id).facility()).isNull();
        assertThat(queries.get(owner, id).resultOutOfDate()).isTrue();
    }

    @Test
    void theExportHasWhatTheUserChoseAndDeletingTheAccountRemovesEverything() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        editing.configure(owner, id, 0, chosen(facilityOf(owner)), Set.of(2));
        runs.run(owner, id);
        editing.filter(owner, id, new ResultFilters(7, new BigDecimal("500"), true, false));

        var exported = accountData.stream().map(source -> source.sections(owner.accountId()))
                .filter(sections -> sections.containsKey("analyses")).findFirst().orElseThrow().get("analyses");

        assertThat(exported).singleElement().satisfies(analysis -> {
            assertThat(analysis).containsEntry("name", "Goods").containsEntry("facility", "Azbel").containsEntry("researchFacility", "Azbel")
                    .containsEntry("sellingBasis", "buy_order");
            assertThat((BigDecimal) analysis.get("flatFee")).isEqualByComparingTo("2500");
            assertThat(analysis).containsEntry("minDaysTraded", 7).containsEntry("showUnobtainableBlueprints", true)
                    .containsEntry("includeItemsWithoutMargin", false);
            assertThat(analysis.get("marketGroups")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
                    .containsExactly(Map.of("id", 2, "name", "Test Goods"));
            assertThat(analysis.get("skills")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).hasSize(1);
        });
        var row = jdbc.sql("SELECT id FROM analysis WHERE public_id = :id").param("id", id.value()).query(Long.class).single();

        jdbc.sql("DELETE FROM account WHERE public_id = :a").param("a", owner.accountId().value()).update();

        for (var table : new String[] {"analysis_branch", "analysis_skill", "analysis_result"}) {
            assertThat(jdbc.sql("SELECT count(*) FROM " + table + " WHERE analysis_id = :id").param("id", row)
                    .query(Integer.class).single()).as(table).isZero();
        }
    }

    /** The panel beside the list (option C of documentation/mockups/analysis-filtering.html, the developer, 2026-12-03). */
    @Test
    void thePanelsFiltersAreKeptWithTheAnalysisAndChooseFromTheStoredResultByTheSde() {
        var owner = owner();
        var id = editing.create(owner, "Everything", Set.of(2, 4));
        price(FREIGHTER, "100000", "100000");
        price(TEST_SCIENCE, "100", "100");
        price(OTHER_SCIENCE, "50", "50");
        store();
        runs.run(owner, id);
        var everything = queries.result(owner, id).total();

        var chosen = new ResultFilters(0, BigDecimal.ZERO, true, true, "  ZETA ", Set.of(4), Set.of(com.eveassist.sde.TechLevel.TWO), true, false);
        editing.filter(owner, id, chosen);

        var kept = queries.get(owner, id).analysis().filters();
        assertThat(kept.name()).isEqualTo("ZETA");
        assertThat(kept.groups()).containsExactly(4);
        assertThat(kept.techLevels()).containsExactly(com.eveassist.sde.TechLevel.TWO);
        assertThat(kept.onlyInvented()).isTrue();
        // only the invented freighter: a Zeta, in group 4, tech II
        var list = queries.result(owner, id);
        assertThat(list.rows()).extracting(AnalysisRow::typeId).containsExactly(FREIGHTER.value());
        assertThat(list.notMatching()).isEqualTo(everything - 1);

        // the panel counts the whole result, whatever is filtered
        var panel = queries.panel(owner, id);
        assertThat(panel.groups()).extracting(BranchNode::id).contains(2, 4);
        assertThat(panel.invented()).isEqualTo(1);
        assertThat(panel.at(com.eveassist.sde.TechLevel.TWO)).isEqualTo(1);
        assertThat(panel.groups().stream().mapToInt(BranchNode::items).sum()).isEqualTo(everything);

        var exported = accountData.stream().map(source -> source.sections(owner.accountId()))
                .filter(sections -> sections.containsKey("analyses")).findFirst().orElseThrow().get("analyses");
        assertThat(exported).singleElement().satisfies(analysis -> assertThat(analysis).containsEntry("filterName", "ZETA")
                .containsEntry("filterMarketGroups", List.of(4)).containsEntry("filterTechLevels", List.of("two"))
                .containsEntry("filterOnlyInvented", true).containsEntry("filterHideNoFigure", false));

        // cleared, everything is listed again
        editing.filter(owner, id, new ResultFilters(0, BigDecimal.ZERO, true, true));
        assertThat(queries.result(owner, id).rows()).hasSize(everything);
    }

    /** Option C of the ways to choose items to build (the developer, 2026-12-04): documentation/requirements/market-analysis.md. */
    @Test
    void aMarkKeepsTheMarginItHadOutlastsARunAndListsOnlyTheMarkedItemsWhenAsked() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        runs.run(owner, id);

        editing.mark(owner, id, HAULER.value(), true);

        var mark = queries.marks(owner, id).get(HAULER.value());
        is(mark.marginWhenMarked(), "82.885");
        // marking again changes nothing, and a mark is no edit of what is run
        editing.mark(owner, id, HAULER.value(), true);
        assertThat(queries.marks(owner, id).get(HAULER.value()).markedAt()).isEqualTo(mark.markedAt());
        assertThat(queries.get(owner, id).resultOutOfDate()).isFalse();

        // a run at a new price replaces the result; the mark stays, with the margin it had
        price(HAULER, "6000", "4000");
        store();
        runs.run(owner, id);
        assertThat(row(owner, id, HAULER).marginPercent()).isNotEqualByComparingTo("82.885");
        is(queries.marks(owner, id).get(HAULER.value()).marginWhenMarked(), "82.885");

        editing.filter(owner, id, new ResultFilters(0, BigDecimal.ZERO, true, true, "", Set.of(), Set.of(), false, false, true));
        assertThat(queries.get(owner, id).analysis().filters().onlyMarked()).isTrue();
        assertThat(queries.result(owner, id).rows()).extracting(AnalysisRow::typeId).containsExactly(HAULER.value());
        assertThat(queries.panel(owner, id).marked()).isEqualTo(1);
        var exported = accountData.stream().map(source -> source.sections(owner.accountId()))
                .filter(sections -> sections.containsKey("analyses")).findFirst().orElseThrow().get("analyses");
        assertThat(exported).singleElement().satisfies(analysis -> {
            assertThat(analysis).containsEntry("filterOnlyMarked", true);
            @SuppressWarnings("unchecked")
            var items = (List<java.util.Map<String, Object>>) analysis.get("markedItems");
            assertThat(items).singleElement().satisfies(item -> assertThat(item).containsEntry("typeId", HAULER.value())
                    .containsEntry("name", "Test Hauler").containsEntry("marginWhenMarkedPercent", mark.marginWhenMarked()));
        });

        // taken off: an item is marked or not, and only marked items are listed, so none
        editing.mark(owner, id, HAULER.value(), false);
        assertThat(queries.marks(owner, id)).isEmpty();
        assertThat(queries.result(owner, id).rows()).isEmpty();

        // an item that is not in the result, and another account's analysis, are as if they did not exist
        assertThatThrownBy(() -> editing.mark(owner, id, TRITANIUM.value(), true)).isInstanceOf(AnalysisNotFoundException.class);
        var other = owner();
        assertThatThrownBy(() -> editing.mark(other, id, HAULER.value(), true)).isInstanceOf(AnalysisNotFoundException.class);
        assertThatThrownBy(() -> editing.mark(other, id, HAULER.value(), false)).isInstanceOf(AnalysisNotFoundException.class);

        // a mark goes with its analysis
        editing.mark(owner, id, HAULER.value(), true);
        editing.delete(owner, id);
        assertThat(jdbc.sql("SELECT count(*) FROM analysis_mark m WHERE NOT EXISTS (SELECT 1 FROM analysis a WHERE a.id = m.analysis_id)")
                .query(Long.class).single()).isZero();
    }

    /** Documentation/requirements/market-analysis.md, Marking items: what a project started from the marked items is given. */
    @Test
    void theMarkedItemsAreOfferedToAProjectWithWhatTheAnalysisBoughtBuiltAndWorkedOut() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        parts(owner, id, PartsMode.BUY);
        runs.run(owner, id);
        assertThat(queries.offersFromMarked(owner, id)).isEmpty();

        editing.mark(owner, id, HAULER.value(), true);

        var bought = queries.offersFromMarked(owner, id);
        assertThat(bought).singleElement().satisfies(offer -> {
            var row = row(owner, id, HAULER);
            assertThat(offer.type()).isEqualTo(HAULER);
            assertThat(offer.quantity()).isEqualTo(row.units());
            // the component has a recipe, so it is a part; Tritanium is a material, and is not
            assertThat(offer.boughtParts()).containsExactly(COMPONENT);
            assertThat(offer.builtParts()).contains(HAULER).doesNotContain(COMPONENT);
            assertThat(offer.analysisUnitCost()).isEqualByComparingTo(row.costPerUnit());
            assertThat(offer.analysisMarginPercent()).isEqualByComparingTo(row.marginPercent());
        });

        // built instead: nothing is bought, and the component is among what was built
        parts(owner, id, PartsMode.BUILD);
        runs.run(owner, id);
        assertThat(queries.offersFromMarked(owner, id)).singleElement().satisfies(offer -> {
            assertThat(offer.boughtParts()).isEmpty();
            assertThat(offer.builtParts()).contains(HAULER, COMPONENT);
        });

        // another account's analysis is as if it did not exist
        var other = owner();
        assertThatThrownBy(() -> queries.offersFromMarked(other, id)).isInstanceOf(AnalysisNotFoundException.class);
    }

    @Test
    void deletingAnAnalysisRemovesIt() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        runs.run(owner, id);

        editing.delete(owner, id);

        assertThat(queries.list(owner)).isEmpty();
        assertThatThrownBy(() -> queries.get(owner, id)).isInstanceOf(AnalysisNotFoundException.class);
    }

    @Test
    void changingTheFacilityOfARunMakesTheResultOutOfDate() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        var facility = facilityOf(owner);
        var was = settingsOf(owner, id);
        editing.configure(owner, id, 0, new AnalysisSettings(facility, was.builder(), was.haulingPerCubicMeter(),
                was.materialPrice(), was.parts(), was.selling(), was.fees()), Set.of(2));
        runs.run(owner, id);
        assertThat(queries.get(owner, id).resultOutOfDate()).isFalse();

        jdbc.sql("WITH i AS (UPDATE facility_index SET index_percent = 8 WHERE activity = 'manufacturing' AND facility_id = (SELECT id FROM facility WHERE public_id = :id)) "
                + "UPDATE facility SET updated_at = clock_timestamp() + interval '1 second' WHERE public_id = :id")
                .param("id", facility.value()).update();

        assertThat(queries.get(owner, id).resultOutOfDate()).isTrue();
        assertThat(queries.list(owner)).singleElement().satisfies(listed -> assertThat(listed.resultOutOfDate()).isTrue());
    }

    @Test
    void amountsFarAboveAnyRealOneAreRefusedAsTheyAreEntered() {
        var huge = new BigDecimal("1e19");
        var was = AnalysisSettings.from(com.eveassist.industry.internal.project.domain.ProjectConfig.defaults(), null);

        assertThatThrownBy(() -> new ResultFilters(1, huge, false, true).requireEnterable()).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Fees(BigDecimal.ONE, BigDecimal.ONE, huge).requireEnterable())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AnalysisSettings(null, was.builder(), huge, was.materialPrice(), was.parts(), was.selling(),
                was.fees()).requireEnterable()).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anAmountStoredAboveWhatMayBeEnteredStillLoads() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        jdbc.sql("""
                UPDATE analysis SET flat_fee = 5e16, isk_per_cubic_meter = 5e16, min_isk_per_day = 5e16 WHERE public_id = :id
                """).param("id", id.value()).update();

        assertThat(queries.get(owner, id).analysis().filters().minIskPerDay()).isEqualByComparingTo("5e16");
        assertThat(queries.list(owner)).hasSize(1);
    }

    @Test
    void aFacilityChangedWhileTheRunIsGoingOnMakesTheResultOutOfDate() {
        var owner = owner();
        var id = editing.create(owner, "Goods", Set.of(2));
        var facility = facilityOf(owner);
        var was = settingsOf(owner, id);
        editing.configure(owner, id, 0, new AnalysisSettings(facility, was.builder(), was.haulingPerCubicMeter(),
                was.materialPrice(), was.parts(), was.selling(), was.fees()), Set.of(2));
        // the change is saved after the run has read the facility and before it ends
        doAnswer(call -> {
            jdbc.sql("WITH i AS (UPDATE facility_index SET index_percent = 8 WHERE activity = 'manufacturing' AND facility_id = (SELECT id FROM facility WHERE public_id = :id)) UPDATE facility SET updated_at = clock_timestamp() WHERE public_id = :id")
                    .param("id", facility.value()).update();
            return call.callRealMethod();
        }).when(adjustedPrices).refresh();

        runs.run(owner, id);

        assertThat(queries.get(owner, id).resultOutOfDate()).isTrue();
    }
}
