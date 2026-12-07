package com.eveassist.industry.internal.facility.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.costing.application.CostingStaleness;
import com.eveassist.industry.internal.project.quote.application.IssueQuoteCommand;
import com.eveassist.industry.internal.project.application.ProjectEditing;
import com.eveassist.industry.internal.project.application.ProjectEntry;
import com.eveassist.industry.internal.project.application.ProjectQueries;
import com.eveassist.industry.internal.project.quote.application.ProjectQuoting;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.application.TwoHaulers;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.facility.domain.StructureType;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.industry.internal.facility.domain.FacilityService;
import com.eveassist.industry.internal.facility.domain.FacilityStructure;
import java.util.Set;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.SecurityBand;
import com.eveassist.sde.TypeId;
import java.util.List;
import java.util.Map;
import com.eveassist.market.AdjustedPriceService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Adding, changing and deleting a facility, on the real tables, with the scenario of {@link TwoHaulers} for the projects that use one. Each
 * test makes its own accounts.
 */
class FacilityEditingIT extends IntegrationTest {

    @Autowired
    FacilityEditing editing;

    @Autowired
    FacilityQueries queries;

    @Autowired
    ProjectEditing projectEditing;

    @Autowired
    ProjectRepository projects;

    @Autowired
    ProjectEntry entry;

    @Autowired
    ProjectQueries projectQueries;

    @Autowired
    ProjectQuoting quoting;

    @Autowired
    AdjustedPriceService adjusted;

    @Autowired
    JdbcClient jdbc;

    private TwoHaulers haulers;

    @BeforeEach
    void adjustedPricesAndScenario() {
        haulers = new TwoHaulers(projectEditing, projects, jdbc);
        esi.adjustedPrice(TRITANIUM.value(), "4");
        esi.adjustedPrice(PILOTS_MINERAL.value(), "8");
        esi.adjustedPrice(COMPONENT.value(), "100");
        adjusted.refresh();
    }

    private static FacilityTerms terms(String tax, String index) {
        return new FacilityTerms(new BigDecimal("1"), BigDecimal.ZERO, new BigDecimal("20"), BigDecimal.ZERO, new BigDecimal("4"),
                new BigDecimal(index), new BigDecimal(tax), new BigDecimal("4"));
    }

    private static FacilityValues azbel(String name, String tax, String index) {
        return new FacilityValues(name, StructureType.AZBEL, terms(tax, index));
    }

    private long versionOf(Viewer owner, ProjectId id) {
        return projects.find(owner, id).orElseThrow().version();
    }

    private FacilityOverview facility(Viewer owner, FacilityId id) {
        return queries.find(owner, id);
    }

    @Test
    void anAddedFacilityIsListedWithItsValuesItsStructureAndWhenItsIndexWasTyped() {
        var owner = viewerFor(newSub());
        var before = Instant.now().minus(Duration.ofSeconds(5));

        var id = editing.add(owner, azbel("  Dodenvale Azbel ", "0", "2.16"));

        var listed = queries.list(owner);
        assertThat(listed).hasSize(1);
        var found = listed.getFirst().facility();
        assertThat(found.id()).isEqualTo(id);
        assertThat(found.name()).isEqualTo("Dodenvale Azbel");
        assertThat(found.structure()).isEqualTo(StructureType.AZBEL.structure());
        assertThat(found.indices().get(IndustryActivity.MANUFACTURING)).isEqualByComparingTo("2.16");
        assertThat(found.typed().structureTimePercent()).isEqualByComparingTo("20");
        assertThat(found.indexEnteredAt()).isAfter(before);
        assertThat(listed.getFirst().draftProjects()).isZero();
    }

    @Test
    void aFacilityWithNoStructureTypeIsAllowed() {
        var owner = viewerFor(newSub());

        var id = editing.add(owner, new FacilityValues("A Fortizar", null, terms("0", "1")));

        assertThat(facility(owner, id).structure()).isNull();
    }

    @Test
    void savingAFormWithNothingChangedMovesNeitherTime() {
        var owner = viewerFor(newSub());
        var id = editing.add(owner, azbel("Azbel", "0", "2.16"));
        var first = facility(owner, id);

        editing.change(owner, id, azbel("Azbel", "0", "2.16"));
        // the same index written with more zeros is the same number
        editing.change(owner, id, azbel("Azbel", "0.0", "2.160000"));

        var again = facility(owner, id);
        assertThat(again.updatedAt()).isEqualTo(first.updatedAt());
        assertThat(again.indexEnteredAt()).isEqualTo(first.indexEnteredAt());
    }

    @Test
    void aChangedValueMovesUpdatedAtAndOnlyAChangedIndexMovesTheTimeItWasTyped() {
        var owner = viewerFor(newSub());
        var id = editing.add(owner, azbel("Azbel", "0", "2.16"));
        var first = facility(owner, id);

        editing.change(owner, id, azbel("Azbel", "1", "2.16"));
        var taxChanged = facility(owner, id);
        assertThat(taxChanged.updatedAt()).isAfter(first.updatedAt());
        assertThat(taxChanged.indexEnteredAt()).isEqualTo(first.indexEnteredAt());
        assertThat(taxChanged.taxes().get(TaxCategory.MANUFACTURING)).isEqualByComparingTo("1");

        editing.change(owner, id, azbel("Azbel", "1", "2.2"));
        var indexChanged = facility(owner, id);
        assertThat(indexChanged.indexEnteredAt()).isAfter(first.indexEnteredAt());
        assertThat(indexChanged.updatedAt()).isAfter(taxChanged.updatedAt());

        editing.change(owner, id, new FacilityValues("Renamed", null, terms("1", "2.2")));
        var renamed = facility(owner, id);
        assertThat(renamed.name()).isEqualTo("Renamed");
        assertThat(renamed.structure()).isNull();
        assertThat(renamed.indexEnteredAt()).isEqualTo(indexChanged.indexEnteredAt());
    }

    private static final int J100640 = 31002357;

    private static FacilityValues inSystem(String name, String index, Map<IndustryActivity, BigDecimal> others) {
        return new FacilityValues(name, StructureType.AZBEL.structure(), terms("0", index), J100640, null, others, List.of(), Map.of(),
                Set.of(FacilityService.MANUFACTURING_PLANT));
    }

    @Test
    void indicesTypedForASystemAreSharedByTheAccountsFacilitiesThereAndChangingThemMarksEachChanged() {
        var owner = viewerFor(newSub());
        var remy = editing.add(owner, inSystem("Remy Martin", "0.13895", Map.of(IndustryActivity.REACTION, new BigDecimal("0.13914"))));
        // a second structure in the system starts from what is there, and saving it leaves the indices as they were
        assertThat(queries.systemIndices(owner, J100640)).containsOnlyKeys(IndustryActivity.MANUFACTURING, IndustryActivity.REACTION);
        var tatara = editing.add(owner, inSystem("Martell Cordon Bleu", "0.13895", Map.of(IndustryActivity.REACTION, new BigDecimal("0.13914"))));
        var remyBefore = facility(owner, remy);
        assertThat(facility(owner, tatara).indices()).containsOnlyKeys(IndustryActivity.MANUFACTURING, IndustryActivity.REACTION);

        // typing a new manufacturing index on the Tatara changes it for the Azbel too
        editing.change(owner, tatara, inSystem("Martell Cordon Bleu", "0.2", Map.of(IndustryActivity.REACTION, new BigDecimal("0.13914"))));

        var remyAfter = facility(owner, remy);
        assertThat(remyAfter.indices().get(IndustryActivity.MANUFACTURING)).isEqualByComparingTo("0.2");
        assertThat(remyAfter.updatedAt()).isAfter(remyBefore.updatedAt());
        assertThat(remyAfter.indexEnteredAt()).isAfter(remyBefore.indexEnteredAt());
        // another account's system indices are its own
        assertThat(queries.systemIndices(viewerFor(newSub()), J100640)).isEmpty();
    }

    @Test
    void aFacilityWithNoSystemKeepsItsOwnIndicesWithItsBandRigsAndTaxes() {
        var owner = viewerFor(newSub());
        var values = new FacilityValues("Secret Azbel", StructureType.AZBEL.structure(), terms("0.5", "1.5"), null, SecurityBand.LOW,
                Map.of(IndustryActivity.COPYING, new BigDecimal("3.7285"), IndustryActivity.INVENTION, new BigDecimal("1.945")),
                List.of(new TypeId(43729)),
                Map.of(TaxCategory.RESEARCH, new BigDecimal("1"), TaxCategory.INVENTION, new BigDecimal("2")),
                Set.of(FacilityService.MANUFACTURING_PLANT, FacilityService.RESEARCH_LAB, FacilityService.INVENTION_LAB));

        var id = editing.add(owner, values);

        var found = facility(owner, id);
        assertThat(found.solarSystemId()).isNull();
        assertThat(found.securityBand()).isEqualTo(SecurityBand.LOW);
        assertThat(found.indices().get(IndustryActivity.MANUFACTURING)).isEqualByComparingTo("1.5");
        assertThat(found.taxes().get(TaxCategory.MANUFACTURING)).isEqualByComparingTo("0.5");
        // every activity's index alike, manufacturing's among them
        assertThat(found.indices()).containsOnlyKeys(IndustryActivity.MANUFACTURING, IndustryActivity.COPYING, IndustryActivity.INVENTION);
        assertThat(found.indices().get(IndustryActivity.COPYING)).isEqualByComparingTo("3.7285");
        assertThat(found.rigs()).containsExactly(new TypeId(43729));
        assertThat(found.services()).containsExactlyInAnyOrder(FacilityService.MANUFACTURING_PLANT, FacilityService.RESEARCH_LAB,
                FacilityService.INVENTION_LAB);
        assertThat(found.taxes()).containsOnlyKeys(TaxCategory.MANUFACTURING, TaxCategory.RESEARCH, TaxCategory.INVENTION);

        // saved again as it was read, with the numbers as stored, nothing moves
        editing.change(owner, id, found.values());
        assertThat(facility(owner, id).updatedAt()).isEqualTo(found.updatedAt());

        // a rig taken off is gone, and an index left out is a gap
        editing.change(owner, id, new FacilityValues("Secret Azbel", StructureType.AZBEL.structure(), terms("0.5", "1.5"), null,
                SecurityBand.LOW, Map.of(IndustryActivity.COPYING, new BigDecimal("3.7285")), List.of(), Map.of(),
                Set.of(FacilityService.MANUFACTURING_PLANT)));
        var changed = facility(owner, id);
        assertThat(changed.rigs()).isEmpty();
        assertThat(changed.indices()).containsOnlyKeys(IndustryActivity.MANUFACTURING, IndustryActivity.COPYING);
        assertThat(changed.taxes()).containsOnlyKeys(TaxCategory.MANUFACTURING);
        assertThat(changed.updatedAt()).isAfter(found.updatedAt());
        // its own indices are not a system's
        assertThat(jdbc.sql("SELECT count(*) FROM system_index WHERE owner_account_id = :owner")
                .param("owner", owner.accountId().value()).query(Integer.class).single()).isZero();
    }

    private static final int DODENVALE = 30003814;

    private static FacilityValues upwell(int type, Integer system, SecurityBand band, List<TypeId> rigs, Set<FacilityService> services) {
        return new FacilityValues("Structure", new FacilityStructure.Upwell(new TypeId(type)), terms("0", "1"), system, band, Map.of(),
                rigs, Map.of(), services);
    }

    @Test
    void anyIndustryStructureOfTheSdeIsStoredByTypeACitadelIncluded() {
        var owner = viewerFor(newSub());
        // an Astrahus, which the old list of structures could not name
        var id = editing.add(owner, upwell(35832, null, null, List.of(), Set.of(FacilityService.MANUFACTURING_PLANT)));

        var found = facility(owner, id);
        assertThat(found.structure()).isEqualTo(new FacilityStructure.Upwell(new TypeId(35832)));
        assertThat(found.services()).containsExactly(FacilityService.MANUFACTURING_PLANT);
        // no such structure
        assertThatThrownBy(() -> editing.add(owner, upwell(999, null, null, List.of(), Set.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whatTheSdeSaysCannotBeFittedIsRefused() {
        var owner = viewerFor(newSub());
        // a Capital Shipyard fits the Azbel and Sotiyo by type, not the Raitaru
        assertThatThrownBy(() -> editing.add(owner, upwell(35825, null, SecurityBand.NULL_OR_WORMHOLE, List.of(),
                Set.of(FacilityService.CAPITAL_SHIPYARD)))).isInstanceOf(IllegalArgumentException.class);
        editing.add(owner, upwell(35826, null, SecurityBand.NULL_OR_WORMHOLE, List.of(), Set.of(FacilityService.CAPITAL_SHIPYARD)));
        // and cannot be onlined in high-sec, nor can a reactor; Dodenvale is high-sec
        assertThatThrownBy(() -> editing.add(owner, upwell(35826, DODENVALE, null, List.of(),
                Set.of(FacilityService.CAPITAL_SHIPYARD)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> editing.add(owner, upwell(35836, DODENVALE, null, List.of(),
                Set.of(FacilityService.BIOCHEMICAL_REACTOR)))).isInstanceOf(IllegalArgumentException.class);
        // a reactor does not fit an engineering complex, nor a reactor rig
        assertThatThrownBy(() -> editing.add(owner, upwell(35826, null, SecurityBand.LOW, List.of(),
                Set.of(FacilityService.BIOCHEMICAL_REACTOR)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> editing.add(owner, upwell(35826, null, SecurityBand.LOW, List.of(new TypeId(46496)),
                Set.of()))).isInstanceOf(IllegalArgumentException.class);
        // a rig of another size is refused, though its group is named: the medium Thukker rig on an Azbel, the large copy
        // rig on a Sotiyo; each fits the structure of its own size
        assertThatThrownBy(() -> editing.add(owner, upwell(35826, null, SecurityBand.LOW, List.of(new TypeId(45640)),
                Set.of()))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> editing.add(owner, upwell(35827, null, SecurityBand.LOW, List.of(new TypeId(43729)),
                Set.of()))).isInstanceOf(IllegalArgumentException.class);
        editing.add(owner, upwell(35825, null, SecurityBand.LOW, List.of(new TypeId(45640)), Set.of()));
        editing.add(owner, upwell(35826, null, SecurityBand.LOW, List.of(new TypeId(43729)), Set.of()));
        // a reactor rig cannot be fitted in high-sec either
        assertThatThrownBy(() -> editing.add(owner, upwell(35836, null, SecurityBand.HIGH, List.of(new TypeId(46496)),
                Set.of()))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anNpcStationHasAFactoryOrALaboratoryAndNoRigs() {
        var owner = viewerFor(newSub());
        var station = new FacilityValues("Dodenvale VIII - Federal Navy Academy", FacilityStructure.NPC_STATION, terms("0.25", "2.21344"),
                DODENVALE, null, Map.of(), List.of(), Map.of(), Set.of(FacilityService.NPC_FACTORY));

        var id = editing.add(owner, station);

        assertThat(facility(owner, id).services()).containsExactly(FacilityService.NPC_FACTORY);
        assertThatThrownBy(() -> new FacilityValues("S", FacilityStructure.NPC_STATION, terms("0", "1"), DODENVALE, null, Map.of(),
                List.of(new TypeId(43729)), Map.of(), Set.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FacilityValues("S", FacilityStructure.NPC_STATION, terms("0", "1"), DODENVALE, null, Map.of(),
                List.of(), Map.of(), Set.of(FacilityService.MANUFACTURING_PLANT))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FacilityValues("S", FacilityStructure.OTHER_UPWELL, terms("0", "1"), DODENVALE, null, Map.of(),
                List.of(), Map.of(), Set.of(FacilityService.NPC_LABORATORY))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aFacilityTakesItsBandFromItsSystemAndHasAtMostThreeRigs() {
        assertThatThrownBy(() -> new FacilityValues("X", null, terms("0", "1"), J100640, SecurityBand.HIGH, Map.of(), List.of(), Map.of(),
                Set.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FacilityValues("X", null, terms("0", "1"), null, SecurityBand.LOW, Map.of(),
                List.of(new TypeId(1), new TypeId(2), new TypeId(3), new TypeId(4)), Map.of(), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void changingAFacilityMakesTheCostingOfADraftThatUsesItOutOfDate() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        var facility = queries.list(owner).getFirst().facility().id();
        entry.cost(owner, id);
        assertThat(projectQueries.details(owner, id).costing().outOfDate()).isEmpty();

        editing.change(owner, facility, azbel("Azbel", "1", "2"));

        assertThat(projectQueries.details(owner, id).costing().outOfDate()).contains(CostingStaleness.FACILITY_CHANGED);
    }

    @Test
    void deletingAFacilityClearsItFromTheDraftsThatUseItAndAddsOneToTheirVersion() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        var facility = queries.list(owner).getFirst().facility().id();
        entry.cost(owner, id);
        var version = versionOf(owner, id);
        assertThat(queries.list(owner).getFirst().draftProjects()).isEqualTo(1);

        var deleted = editing.delete(owner, facility);

        assertThat(deleted.draftProjectsChanged()).isEqualTo(1);
        assertThat(queries.list(owner)).isEmpty();
        assertThat(projects.find(owner, id).orElseThrow().config().defaultFacility()).isNull();
        // the version moved, so the costing made with the facility no longer looks current
        assertThat(versionOf(owner, id)).isEqualTo(version + 1);
        assertThat(projectQueries.details(owner, id).costing().outOfDate()).contains(CostingStaleness.PROJECT_EDITED);
    }

    /** A Draft's research facility is one it uses: changing it puts the costing out of date, and deleting it moves the version. */
    @Test
    void aDraftsResearchFacilityIsOneItUses() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        var research = editing.add(owner, azbel("Laboratory", "0", "1"));
        var project = projects.find(owner, id).orElseThrow();
        project.researchFacility(research);
        projects.save(owner, project);
        entry.cost(owner, id);
        assertThat(projectQueries.details(owner, id).costing().outOfDate()).isEmpty();
        assertThat(outOfDateInTheList(owner)).isFalse();
        assertThat(queries.list(owner).stream().filter(line -> line.facility().id().equals(research)).findFirst().orElseThrow()
                .draftProjects()).as("the Drafts the page says use it").isEqualTo(1);

        editing.change(owner, research, azbel("Laboratory", "1", "2"));

        assertThat(projectQueries.details(owner, id).costing().outOfDate()).contains(CostingStaleness.FACILITY_CHANGED);
        assertThat(outOfDateInTheList(owner)).isTrue();

        var version = versionOf(owner, id);
        assertThat(editing.delete(owner, research).draftProjectsChanged()).isEqualTo(1);
        assertThat(versionOf(owner, id)).isEqualTo(version + 1);
        assertThat(projects.find(owner, id).orElseThrow().invention().researchFacility()).isNull();
    }

    private boolean outOfDateInTheList(Viewer owner) {
        var sdeVersion = jdbc.sql("SELECT costed_sde_version FROM project_costing c JOIN project p ON p.id = c.project_id "
                + "WHERE p.owner_account_id = :owner").param("owner", owner.accountId().value()).query(String.class).single();
        return projects.overviews(owner, sdeVersion, false).getFirst().outOfDate();
    }

    @Test
    void deletingAFacilityLeavesAQuotedProjectAndItsQuoteAlone() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        var facility = queries.list(owner).getFirst().facility().id();
        entry.cost(owner, id);
        quoting.issue(owner, new IssueQuoteCommand(id, versionOf(owner, id), "Buyer", null, Instant.now().plus(Duration.ofDays(7))));
        var version = versionOf(owner, id);
        assertThat(queries.list(owner).getFirst().draftProjects()).isZero();

        var deleted = editing.delete(owner, facility);

        assertThat(deleted.draftProjectsChanged()).isZero();
        assertThat(versionOf(owner, id)).isEqualTo(version);
        // the quote holds the facility's values and not a reference to it
        assertThat(projectQueries.details(owner, id).costing().frozen()).isTrue();
        assertThat(projectQueries.details(owner, id).costing().costing().document().quote()).isNotNull();
    }

    @Test
    void anotherAccountsFacilityLooksMissing() {
        var owner = viewerFor(newSub());
        var stranger = viewerFor(newSub());
        var id = editing.add(owner, azbel("Mine", "0", "2"));

        assertThatThrownBy(() -> editing.change(stranger, id, azbel("Taken", "0", "2"))).isInstanceOf(FacilityNotFoundException.class);
        assertThatThrownBy(() -> editing.delete(stranger, id)).isInstanceOf(FacilityNotFoundException.class);
        assertThatThrownBy(() -> queries.find(stranger, id)).isInstanceOf(FacilityNotFoundException.class);
        assertThat(queries.list(stranger)).isEmpty();
        assertThat(facility(owner, id).name()).isEqualTo("Mine");
    }

    @Test
    void aBlankOrOverlongNameAndAPercentOutOfRangeAreRefusedWhateverThePageAllowed() {
        assertThatThrownBy(() -> new FacilityValues("   ", null, terms("0", "2"))).isInstanceOf(InvalidFacilityNameException.class);
        assertThatThrownBy(() -> new FacilityValues(null, null, terms("0", "2"))).isInstanceOf(InvalidFacilityNameException.class);
        assertThatThrownBy(() -> new FacilityValues("x".repeat(101), null, terms("0", "2"))).isInstanceOf(InvalidFacilityNameException.class);
        assertThat(new FacilityValues("x".repeat(100), null, terms("0", "2")).name()).hasSize(100);
        assertThatThrownBy(() -> terms("101", "2")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aStructureTypeProposesItsOwnBonusesAndIsFoundByItsKey() {
        assertThat(StructureType.AZBEL.timePercent()).isEqualByComparingTo("20");
        assertThat(StructureType.AZBEL.costPercent()).isEqualByComparingTo("4");
        assertThat(StructureType.AZBEL.materialPercent()).isEqualByComparingTo("1");
        assertThat(StructureType.ofKey("npc_station")).contains(StructureType.NPC_STATION);
        assertThat(StructureType.ofKey(" raitaru ")).contains(StructureType.RAITARU);
        assertThat(StructureType.ofKey("fortizar")).isEmpty();
        assertThat(StructureType.ofKey("")).isEmpty();
        assertThat(StructureType.ofKey(null)).isEmpty();
    }
}
