package com.eveassist.industry.internal.project.quote.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eveassist.IntegrationTest;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.application.ChangeProjectQuantityCommand;
import com.eveassist.industry.internal.project.application.ProjectChangedException;
import com.eveassist.industry.internal.project.application.ProjectEditing;
import com.eveassist.industry.internal.project.application.ProjectEntry;
import com.eveassist.industry.internal.project.application.ProjectNotFoundException;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.application.SetProjectConfigCommand;
import com.eveassist.industry.internal.project.application.TwoHaulers;
import com.eveassist.industry.internal.project.costing.application.CostingOutOfDateException;
import com.eveassist.industry.internal.project.costing.application.ProjectCostings;
import com.eveassist.industry.internal.project.costing.domain.ProjectWarning;
import com.eveassist.industry.internal.project.costing.domain.ProjectWarning.Kind;
import com.eveassist.industry.internal.project.domain.ProjectLockedException;
import com.eveassist.industry.internal.project.domain.ProjectStatus;
import com.eveassist.market.AdjustedPriceService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Issuing a quote, making a new version from one, and deleting one, on the real tables, with the scenario of {@link TwoHaulers}: costed it
 * is 11,344.984 ISK, and the 20% margin quote rounds up to 15,000. Each test makes its own accounts.
 */
class ProjectQuotingIT extends IntegrationTest {

    @Autowired
    ProjectQuoting quoting;

    @Autowired
    ProjectQuoteQueries queries;

    @Autowired
    ProjectEntry entry;

    @Autowired
    ProjectCostings costings;

    @Autowired
    ProjectEditing editing;

    @Autowired
    ProjectRepository projects;

    @Autowired
    AdjustedPriceService adjusted;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ProjectQuoteRepository quotes;

    private TwoHaulers haulers;

    @BeforeEach
    void adjustedPricesAndScenario() {
        haulers = new TwoHaulers(editing, projects, jdbc);
        esi.adjustedPrice(TRITANIUM.value(), "4");
        esi.adjustedPrice(PILOTS_MINERAL.value(), "8");
        esi.adjustedPrice(COMPONENT.value(), "100");
        adjusted.refresh();
    }

    private static Instant inAWeek() {
        return Instant.now().plus(Duration.ofDays(7));
    }

    /** Costs the project and issues a quote from it, as the developer would. */
    private QuoteIssued issueQuote(Viewer owner, ProjectId id) {
        entry.cost(owner, id);
        var version = projects.find(owner, id).orElseThrow().version();
        return quoting.issue(owner, new IssueQuoteCommand(id, version, "Buyer", "deliver by contract", inAWeek()));
    }

    private long versionOf(Viewer owner, ProjectId id) {
        return projects.find(owner, id).orElseThrow().version();
    }

    @Test
    void issuingQuotesTheStoredCostingAndLocksTheProject() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        entry.cost(owner, id);
        var costed = costings.latest(owner, id).orElseThrow();
        var costedTrace = costings.latestTrace(owner, id).orElseThrow();
        var version = versionOf(owner, id);
        // whole seconds, because the database keeps microseconds and rounds a finer time
        var expires = inAWeek().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);

        var issued = quoting.issue(owner, new IssueQuoteCommand(id, version, "  Buyer ", "deliver by contract", expires));

        assertThat(issued.number()).isEqualTo(1);
        assertThat(issued.projectVersion()).isEqualTo(version + 1);
        var project = projects.find(owner, id).orElseThrow();
        assertThat(project.status()).isEqualTo(ProjectStatus.QUOTED);
        assertThat(project.lastQuoteNumber()).isEqualTo(1);
        assertThat(project.version()).isEqualTo(version + 1);

        var summary = queries.list(owner, id).getFirst();
        assertThat(summary.number()).isEqualTo(1);
        assertThat(summary.buyerName()).isEqualTo("Buyer");
        assertThat(summary.note()).isEqualTo("deliver by contract");
        assertThat(summary.mode()).isEqualTo("margin");
        assertThat(summary.price()).isEqualByComparingTo("15000");
        assertThat(summary.deliveredCost()).isEqualByComparingTo("11344.98");
        assertThat(summary.expiresAt()).isEqualTo(expires);
        // the quote's costing and trace are exactly what was costed, and the Draft has none of its own any more
        assertThat(queries.quote(owner, id, 1).costing().document()).isEqualTo(costed.document());
        assertThat(queries.quote(owner, id, 1).costing().costedProjectVersion()).isEqualTo(costed.costedProjectVersion());
        assertThat(queries.trace(owner, id, 1)).isEqualTo(costedTrace);
        assertThat(costings.latest(owner, id)).isEmpty();
        // and the project is locked
        assertThatThrownBy(() -> editing.changeQuantity(owner, new ChangeProjectQuantityCommand(id, HAULER, 9, version + 1)))
                .isInstanceOf(ProjectLockedException.class);
        assertThatThrownBy(() -> entry.cost(owner, id)).isInstanceOf(ProjectLockedException.class);
    }

    /**
     * A stored example of format 1 of a quote's inputs, written by the application on 2026-11-18 from the two Haulers of this class. A
     * quote issued with it long ago must still be restorable, so it is put in as it is, and a new version is made from it. A change to the
     * records or the mapper that stops it from being restored fails here, and not when someone makes a new version from an old quote.
     */
    @Test
    void aStoredExampleOfFormatOneOfAQuotesInputsStillMakesANewVersion() throws Exception {
        var owner = viewerFor(newSub());
        var facility = haulers.azbel(owner, "2");
        var id = haulers.project(owner, facility);
        var example = new String(getClass().getResourceAsStream("/documents/quote-inputs-v1.json").readAllBytes());
        entry.cost(owner, id);
        var project = projects.find(owner, id).orElseThrow();
        jdbc.sql("""
                INSERT INTO project_quote (project_id, number, mode, price, inputs_format_version, inputs)
                SELECT p.id, 1, 'margin', 15000, 1, CAST(:inputs AS jsonb) FROM project p WHERE p.public_id = :id
                """).param("id", id.value()).param("inputs", example).update();
        jdbc.sql("UPDATE project SET status = 'quoted', last_quote_number = 1 WHERE public_id = :id").param("id", id.value()).update();

        var result = quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, project.version()));

        // the example's facility is not any facility of this account, so it is reported as gone and the rest is restored
        assertThat(result.goneFacilities()).hasSize(1);
        var draft = projects.find(owner, id).orElseThrow();
        assertThat(draft.draft()).isTrue();
        assertThat(draft.products()).extracting(p -> p.type().value(), p -> p.quantity()).containsExactly(org.assertj.core.groups.Tuple.tuple(1001, 2L));
        assertThat(draft.boughtParts()).isEmpty();
        // the stored example is from when the skills were on the items: they are the builder's now
        assertThat(draft.config().builder().skillLevels()).hasSize(2);
        assertThat(draft.prices()).containsOnlyKeys(TRITANIUM, PILOTS_MINERAL);
        assertThat(draft.config().builder().industry()).isEqualTo(5);
        assertThat(draft.config().priceSide()).isEqualTo(com.eveassist.industry.internal.project.domain.PriceSide.SELL);
    }

    @Test
    void aBuyerOrNoteLeftOutIsTheOneTheDraftHasAndTheQuoteKeepsWhatItWasIssuedWith() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        var project = projects.find(owner, id).orElseThrow();
        editing.setConfig(owner, new SetProjectConfigCommand(id, project.config().withBuyer("Draft buyer", "draft note"),
                project.version()));
        entry.cost(owner, id);

        quoting.issue(owner, new IssueQuoteCommand(id, versionOf(owner, id), null, "   ", null));

        var summary = queries.list(owner, id).getFirst();
        assertThat(summary.buyerName()).isEqualTo("Draft buyer");
        assertThat(summary.note()).isEqualTo("draft note");
        assertThat(summary.expiresAt()).isNull();
    }

    @Test
    void aQuoteIsRefusedWhenThereIsNoCostingForTheVersionOrItCannotBeQuoted() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        var version = versionOf(owner, id);

        // never costed
        assertThatThrownBy(() -> quoting.issue(owner, new IssueQuoteCommand(id, version, "B", null, null)))
                .isInstanceOf(CostingOutOfDateException.class);

        // costed, and then edited: the costing is for an earlier version
        entry.cost(owner, id);
        var costedAt = versionOf(owner, id);
        editing.changeQuantity(owner, new ChangeProjectQuantityCommand(id, HAULER, 3, costedAt));
        var edited = versionOf(owner, id);
        assertThatThrownBy(() -> quoting.issue(owner, new IssueQuoteCommand(id, edited, "B", null, null)))
                .isInstanceOf(CostingOutOfDateException.class);

        // what the developer saw is not the version it is at now
        assertThatThrownBy(() -> quoting.issue(owner, new IssueQuoteCommand(id, costedAt, "B", null, null)))
                .isInstanceOf(ProjectChangedException.class);

        // nothing was changed by any of these
        var project = projects.find(owner, id).orElseThrow();
        assertThat(project.draft()).isTrue();
        assertThat(project.lastQuoteNumber()).isZero();
        assertThat(queries.list(owner, id)).isEmpty();
    }

    @Test
    void aCostingWithABlockingWarningCannotBeQuoted() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, null);
        var run = entry.cost(owner, id);
        assertThat(run.result().warnings()).contains(new ProjectWarning(Kind.NO_FACILITY, HAULER));

        assertThatThrownBy(() -> quoting.issue(owner, new IssueQuoteCommand(id, versionOf(owner, id), "B", null, null)))
                .isInstanceOf(NotQuotableException.class);
        assertThat(projects.find(owner, id).orElseThrow().draft()).isTrue();
    }

    @Test
    void anExpiryInThePastAndTextThatIsTooLongAreRefused() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        entry.cost(owner, id);
        var version = versionOf(owner, id);

        assertThatThrownBy(() -> quoting.issue(owner, new IssueQuoteCommand(id, version, "B", null, Instant.now().minusSeconds(60))))
                .isInstanceOf(InvalidQuoteException.class);
        assertThatThrownBy(() -> new IssueQuoteCommand(id, version, "x".repeat(101), null, null))
                .isInstanceOf(InvalidQuoteException.class);
        assertThatThrownBy(() -> new IssueQuoteCommand(id, version, null, "x".repeat(1001), null))
                .isInstanceOf(InvalidQuoteException.class);
        assertThat(projects.find(owner, id).orElseThrow().draft()).isTrue();
    }

    @Test
    void aQuotedProjectCannotBeQuotedAgainAndAnotherAccountsProjectLooksMissing() {
        var owner = viewerFor(newSub());
        var other = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        issueQuote(owner, id);
        var version = versionOf(owner, id);

        assertThatThrownBy(() -> quoting.issue(owner, new IssueQuoteCommand(id, version, "B", null, null)))
                .isInstanceOf(ProjectLockedException.class);
        assertThatThrownBy(() -> quoting.issue(other, new IssueQuoteCommand(id, version, "B", null, null)))
                .isInstanceOf(ProjectNotFoundException.class);
        assertThatThrownBy(() -> queries.list(other, id)).isInstanceOf(ProjectNotFoundException.class);
        assertThatThrownBy(() -> queries.quote(other, id, 1)).isInstanceOf(QuoteNotFoundException.class);
        assertThatThrownBy(() -> queries.trace(other, id, 1)).isInstanceOf(QuoteNotFoundException.class);
    }

    @Test
    void aNewVersionRestoresTheInputsAndCostsExactlyWhatTheQuoteWasCosted() {
        var owner = viewerFor(newSub());
        var facility = haulers.azbel(owner, "2");
        var id = haulers.project(owner, facility);
        var before = projects.find(owner, id).orElseThrow();
        issueQuote(owner, id);
        var quoted = queries.quote(owner, id, 1).costing();

        var result = quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));

        assertThat(result.changedFacilities()).isEmpty();
        assertThat(result.goneFacilities()).isEmpty();
        var draft = projects.find(owner, id).orElseThrow();
        assertThat(draft.draft()).isTrue();
        assertThat(draft.version()).isEqualTo(result.project().version());
        assertThat(draft.version()).isGreaterThan(before.version());
        assertThat(draft.lastQuoteNumber()).isEqualTo(1);
        // the inputs are what the quote was issued from, down to the facility, the items' skills and the project's own prices
        assertThat(draft.products()).isEqualTo(before.products());
        assertThat(draft.boughtParts()).isEqualTo(before.boughtParts());
        assertThat(draft.items()).usingRecursiveComparison().withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(before.items());
        assertThat(draft.prices()).usingRecursiveComparison().withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(before.prices());
        assertThat(draft.config().defaultFacility()).isEqualTo(facility);
        assertThat(draft.config().builder()).isEqualTo(before.config().builder());
        // it has no costing until it is costed, and costing it gives the quote's number to the digit
        assertThat(costings.latest(owner, id)).isEmpty();
        var again = entry.cost(owner, id).result().cost();
        assertThat(again.deliveredCost()).isEqualByComparingTo(quoted.document().deliveredCost());
        assertThat(again.quote().price()).isEqualByComparingTo("15000");
    }

    @Test
    void theEarlierQuoteStaysAsItWasSentWhenALaterOneIsIssued() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        issueQuote(owner, id);
        var first = queries.quote(owner, id, 1);
        quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));
        editing.changeQuantity(owner, new ChangeProjectQuantityCommand(id, HAULER, 3, versionOf(owner, id)));

        var second = issueQuote(owner, id);

        assertThat(second.number()).isEqualTo(2);
        var secondQuote = queries.quote(owner, id, 2);
        assertThat(secondQuote.quote().price()).isGreaterThan(first.quote().price());
        // the first quote did not move
        assertThat(queries.quote(owner, id, 1)).isEqualTo(first);
        assertThat(queries.list(owner, id)).extracting(ProjectQuoteRepository.QuoteSummary::number).containsExactly(1, 2);
    }

    @Test
    void aFacilityThatChangedAfterTheQuoteIsReportedAndUsedAsItIsNow() {
        var owner = viewerFor(newSub());
        var facility = haulers.azbel(owner, "2");
        var id = haulers.project(owner, facility);
        issueQuote(owner, id);
        var quotedInstall = queries.quote(owner, id, 1).costing().document().lines().get(1).amount();
        jdbc.sql("UPDATE facility_index SET index_percent = 3 WHERE activity = 'manufacturing' AND facility_id = (SELECT id FROM facility WHERE public_id = :id)").param("id", facility.value()).update();

        var result = quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));

        assertThat(result.changedFacilities()).containsExactly(facility);
        assertThat(result.goneFacilities()).isEmpty();
        assertThat(projects.find(owner, id).orElseThrow().config().defaultFacility()).isEqualTo(facility);
        // costing it again uses the facility as it is now, so the install cost differs from the quote's
        var install = entry.cost(owner, id).result().cost().amount(com.eveassist.industry.internal.project.costing.domain.CostLine.Component.INSTALL_COST);
        assertThat(install).isGreaterThan(quotedInstall);
        // the quote itself still holds what it was costed with
        assertThat(queries.quote(owner, id, 1).costing().document().lines().get(1).amount()).isEqualByComparingTo(quotedInstall);
    }

    @Test
    void aFacilityThatWasDeletedAfterTheQuoteIsReportedAndCostingSaysItIsMissing() {
        var owner = viewerFor(newSub());
        var facility = haulers.azbel(owner, "2");
        var id = haulers.project(owner, facility);
        issueQuote(owner, id);
        jdbc.sql("DELETE FROM facility WHERE public_id = :id").param("id", facility.value()).update();

        var result = quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));

        assertThat(result.goneFacilities()).containsExactly(facility);
        assertThat(projects.find(owner, id).orElseThrow().config().defaultFacility()).isNull();
        assertThat(entry.cost(owner, id).result().warnings()).contains(new ProjectWarning(Kind.NO_FACILITY, HAULER));
    }

    @Test
    void aNewVersionNeedsAQuotedProjectAQuoteThatExistsAndTheVersionTheCallerSaw() {
        var owner = viewerFor(newSub());
        var other = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        assertThatThrownBy(() -> quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id))))
                .isInstanceOf(ProjectNotQuotedException.class);
        issueQuote(owner, id);
        var version = versionOf(owner, id);

        assertThatThrownBy(() -> quoting.newVersionFrom(owner, new NewVersionCommand(id, 9, version)))
                .isInstanceOf(QuoteNotFoundException.class);
        assertThatThrownBy(() -> quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, version - 1)))
                .isInstanceOf(ProjectChangedException.class);
        assertThatThrownBy(() -> quoting.newVersionFrom(other, new NewVersionCommand(id, 1, version)))
                .isInstanceOf(ProjectNotFoundException.class);
        assertThat(projects.find(owner, id).orElseThrow().status()).isEqualTo(ProjectStatus.QUOTED);
    }

    @Test
    void quoteNumbersAreNeverReusedAfterAQuoteIsDeleted() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        issueQuote(owner, id);
        quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));
        assertThat(issueQuote(owner, id).number()).isEqualTo(2);

        var deleted = quoting.deleteQuote(owner, id, 2, AfterDelete.PREVIOUS);

        // quote 1 still stands, so the project stays Quoted
        assertThat(deleted.projectReopened()).isFalse();
        assertThat(projects.find(owner, id).orElseThrow().status()).isEqualTo(ProjectStatus.QUOTED);
        quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));
        assertThat(issueQuote(owner, id).number()).as("2 is not used again").isEqualTo(3);
    }

    @Test
    void deletingTheOnlyQuoteOfAQuotedProjectMakesItADraftAgainAndTakesTheCostingAndTrace() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        issueQuote(owner, id);
        var version = versionOf(owner, id);

        var deleted = quoting.deleteQuote(owner, id, 1, null);

        assertThat(deleted.projectReopened()).isTrue();
        var project = projects.find(owner, id).orElseThrow();
        assertThat(project.draft()).isTrue();
        assertThat(project.version()).isEqualTo(version + 1);
        assertThat(project.lastQuoteNumber()).isEqualTo(1);
        assertThat(queries.list(owner, id)).isEmpty();
        assertThat(jdbc.sql("""
                SELECT count(*) FROM project_costing c JOIN project p ON p.id = c.project_id WHERE p.public_id = :id
                """).param("id", id.value()).query(Integer.class).single()).isZero();
        // the Draft can be edited and costed again
        editing.changeQuantity(owner, new ChangeProjectQuantityCommand(id, HAULER, 3, project.version()));
    }

    @Test
    void deletingAQuoteThatIsNotThereOrIsAnotherAccountsIsNotFound() {
        var owner = viewerFor(newSub());
        var other = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        issueQuote(owner, id);

        assertThatThrownBy(() -> quoting.deleteQuote(owner, id, 7, null)).isInstanceOf(QuoteNotFoundException.class);
        assertThatThrownBy(() -> quoting.deleteQuote(other, id, 1, null)).isInstanceOf(QuoteNotFoundException.class);
        assertThat(queries.list(owner, id)).hasSize(1);
    }

    @Test
    void aCostingMadeBeforeAFacilityChangeCannotBeQuoted() {
        var owner = viewerFor(newSub());
        var facility = haulers.azbel(owner, "2");
        var id = haulers.project(owner, facility);
        entry.cost(owner, id);
        var version = versionOf(owner, id);
        // what changing a facility writes: the new value and when it changed
        jdbc.sql("WITH i AS (UPDATE facility_index SET index_percent = 8 WHERE activity = 'manufacturing' AND facility_id = (SELECT id FROM facility WHERE public_id = :id)) "
                + "UPDATE facility SET updated_at = clock_timestamp() + interval '1 second' WHERE public_id = :id")
                .param("id", facility.value()).update();

        assertThatThrownBy(() -> quoting.issue(owner, new IssueQuoteCommand(id, version, "B", null, null)))
                .isInstanceOf(CostingOutOfDateException.class);
        assertThat(queries.list(owner, id)).isEmpty();
    }

    @Test
    void aQuotesTotalIsWhatItsPricesPerUnitAddUpTo() {
        var owner = viewerFor(newSub());
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        editing.changeQuantity(owner, new ChangeProjectQuantityCommand(id, HAULER, 7, versionOf(owner, id)));
        entry.cost(owner, id);
        var calculated = costings.latest(owner, id).orElseThrow().document().quote().price();

        quoting.issue(owner, new IssueQuoteCommand(id, versionOf(owner, id), "B", null, null));

        var price = queries.list(owner, id).getFirst().price();
        var unit = jdbc.sql("""
                SELECT (q.inputs -> 'products' -> 0 ->> 'unitPrice')::numeric FROM project_quote q JOIN project p ON p.id = q.project_id
                WHERE p.public_id = :id
                """).param("id", id.value()).query(java.math.BigDecimal.class).single();
        assertThat(price).isEqualByComparingTo(unit.multiply(java.math.BigDecimal.valueOf(7))).isGreaterThanOrEqualTo(calculated);
    }

    /** Quote 1 for 2 Haulers, then quote 2 for 9. */
    private ProjectId twoQuotes(Viewer owner) {
        var id = haulers.project(owner, haulers.azbel(owner, "2"));
        issueQuote(owner, id);
        quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));
        editing.changeQuantity(owner, new ChangeProjectQuantityCommand(id, HAULER, 9, versionOf(owner, id)));
        issueQuote(owner, id);
        return id;
    }

    @Test
    void deletingTheLatestQuoteWithoutSayingWhatTheProjectBecomesDeletesNothing() {
        var owner = viewerFor(newSub());
        var id = twoQuotes(owner);
        var version = versionOf(owner, id);

        assertThatThrownBy(() -> quoting.deleteQuote(owner, id, 2, null)).isInstanceOf(QuoteChoiceNeededException.class);

        assertThat(queries.list(owner, id)).hasSize(2);
        assertThat(versionOf(owner, id)).isEqualTo(version);
    }

    @Test
    void deletingTheLatestQuoteAsADraftKeepsTheProductsItHas() {
        var owner = viewerFor(newSub());
        var id = twoQuotes(owner);
        var version = versionOf(owner, id);

        var deleted = quoting.deleteQuote(owner, id, 2, AfterDelete.DRAFT);

        assertThat(deleted.projectReopened()).isTrue();
        var project = projects.find(owner, id).orElseThrow();
        assertThat(project.draft()).isTrue();
        assertThat(project.version()).isEqualTo(version + 1);
        assertThat(project.products()).extracting(p -> p.quantity()).containsExactly(9L);
        assertThat(queries.list(owner, id)).hasSize(1);
    }

    @Test
    void deletingTheLatestQuoteAndGoingBackPutsThePreviousQuotesProductsInAndStaysQuoted() {
        var owner = viewerFor(newSub());
        var id = twoQuotes(owner);

        var deleted = quoting.deleteQuote(owner, id, 2, AfterDelete.PREVIOUS);

        assertThat(deleted.projectReopened()).isFalse();
        var project = projects.find(owner, id).orElseThrow();
        assertThat(project.status()).isEqualTo(ProjectStatus.QUOTED);
        assertThat(project.products()).extracting(p -> p.quantity()).containsExactly(2L);
        assertThat(queries.list(owner, id)).extracting(ProjectQuoteRepository.QuoteSummary::number).containsExactly(1);
    }

    @Test
    void deletingAnOlderQuoteAsksNothingAndLeavesTheProjectAsItIs() {
        var owner = viewerFor(newSub());
        var id = twoQuotes(owner);
        var version = versionOf(owner, id);

        quoting.deleteQuote(owner, id, 1, AfterDelete.DRAFT);

        assertThat(projects.find(owner, id).orElseThrow().status()).isEqualTo(ProjectStatus.QUOTED);
        assertThat(versionOf(owner, id)).isEqualTo(version);
    }

    // Invention (step 5 of documentation/architecture/invention-in-plans-and-projects.md). A quote with an invented item is issued as
    // any other since the developer lifted P3's block on 2026-12-06.

    private static final com.eveassist.sde.TypeId FREIGHTER = new com.eveassist.sde.TypeId(1020);

    private static com.eveassist.market.JitaQuote quote(int type, String sell, String buy) {
        return new com.eveassist.market.JitaQuote(new com.eveassist.sde.TypeId(type), new BigDecimal(sell), new BigDecimal(buy),
                Instant.parse("2026-11-18T12:00:00Z"));
    }

    /** A laboratory that copies and invents, with an index of 10% for each and the SCC surcharge of 4%. */
    private FacilityId laboratory(Viewer owner) {
        var id = java.util.UUID.randomUUID();
        jdbc.sql("""
                WITH f AS (INSERT INTO facility (public_id, owner_account_id, name, scc_surcharge_percent) VALUES (:id, :owner, 'Lab', 4)
                    RETURNING id),
                s AS (INSERT INTO facility_service (facility_id, service) SELECT id, s FROM f, unnest(ARRAY['research_lab', 'invention_lab']) s)
                INSERT INTO facility_index (facility_id, activity, index_percent) SELECT id, a, 10 FROM f, unnest(ARRAY['copying', 'invention']) a
                """).param("id", id).param("owner", owner.accountId().value()).update();
        return new FacilityId(id);
    }

    /**
     * A Zeta Freighter with no row of its own, so built from invented copies because the project invents by default, at the cheapest
     * decryptor, researched at the laboratory: costed, and quoted with the costing's price.
     */
    private ProjectId quotedFreighter(Viewer owner, FacilityId lab) {
        var id = projects.create(owner, "Invented", null);
        var version = editing.addProduct(owner, new com.eveassist.industry.internal.project.application.AddProjectProductCommand(id,
                FREIGHTER, 1, 0), java.util.Map.of(TRITANIUM, quote(34, "5", "4"), new com.eveassist.sde.TypeId(4001),
                quote(4001, "100000", "90000"), new com.eveassist.sde.TypeId(4002), quote(4002, "50000", "45000"),
                new com.eveassist.sde.TypeId(4101), quote(4101, "2000000", "2000000"), new com.eveassist.sde.TypeId(2022),
                quote(2022, "10", "10"))).version();
        editing.setConfig(owner, new SetProjectConfigCommand(id, com.eveassist.industry.internal.project.domain.ProjectConfig.defaults()
                .withDefaultFacility(haulers.azbel(owner, "2")), version));
        var project = projects.find(owner, id).orElseThrow();
        project.researchFacility(lab);
        projects.save(owner, project);
        entry.cost(owner, id);
        quoting.issue(owner, new IssueQuoteCommand(id, versionOf(owner, id), "Buyer", null, inAWeek()));
        return id;
    }

    /**
     * Stores a quote of the Draft's latest costing, which has no research facility and so cannot be issued: a quote stored with what
     * the inputs gave, as a project quoted when the facility was chosen and later deleted would hold.
     */
    private void storeQuote(Viewer owner, ProjectId id) {
        var project = projects.find(owner, id).orElseThrow();
        var costing = costings.latest(owner, id).orElseThrow();
        // a costing without its research facility's fees blocks the quote, and the repository checks that as well
        jdbc.sql("UPDATE project_costing SET quotable = true WHERE quote_id IS NULL AND project_id = "
                + "(SELECT id FROM project WHERE public_id = :id)").param("id", id.value()).update();
        quotes.issue(owner, id, project.version(), new ProjectQuoteRepository.NewQuote("Buyer", null, inAWeek(), "margin",
                costing.document().quote().price(), quoting.inputsOf(owner, project))).orElseThrow();
    }

    @Test
    void anEarlierQuoteBringsBackTheResearchFacilityItWasCostedWith() {
        var owner = viewerFor(newSub());
        var lab = laboratory(owner);
        var id = quotedFreighter(owner, lab);
        // a second quote with no research facility
        quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));
        var draft = projects.find(owner, id).orElseThrow();
        draft.researchFacility(null);
        projects.save(owner, draft);
        entry.cost(owner, id);
        storeQuote(owner, id);

        quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));

        assertThat(projects.find(owner, id).orElseThrow().invention().researchFacility()).isEqualTo(lab);
    }

    @Test
    void aNewVersionFromAQuoteWithAnInventedItemCostsWhatTheQuoteWasCosted() {
        var owner = viewerFor(newSub());
        var lab = laboratory(owner);
        var id = quotedFreighter(owner, lab);
        var before = projects.find(owner, id).orElseThrow();
        var quoted = queries.quote(owner, id, 1).costing();

        var result = quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));

        assertThat(result.changedFacilities()).isEmpty();
        assertThat(result.goneFacilities()).isEmpty();
        var draft = projects.find(owner, id).orElseThrow();
        assertThat(draft.invention()).isEqualTo(before.invention());
        assertThat(draft.invention().researchFacility()).isEqualTo(lab);
        assertThat(draft.invention().byDefault()).isTrue();
        var again = entry.cost(owner, id).result();
        assertThat(again.cost().deliveredCost()).isEqualByComparingTo(quoted.document().deliveredCost());
        // the quote's costing names the copy: the drone's from contracts, no decryptor, and the invention fee on the Freighter's
        // 5 x 4 = 20 ISK: 2% = 0.4 at 10% and 4% = 0.056
        assertThat(quoted.document().invented()).singleElement().satisfies(line -> {
            assertThat(line.type()).isEqualTo(1020);
            assertThat(line.source()).isEqualTo(2022);
            assertThat(line.decryptor()).isNull();
            assertThat(line.techOneCopyBought()).isTrue();
            assertThat(line.copyingFee()).isNull();
            assertThat(line.inventionFee()).isEqualByComparingTo("0.056");
            assertThat(line.runsBuilt()).isEqualTo(1);
            assertThat(line.perRun()).isEqualByComparingTo(again.invented().get(FREIGHTER).perRun());
        });
        assertThat(queries.trace(owner, id, 1).attempts()).singleElement().satisfies(attempt -> {
            assertThat(attempt.copying()).isNull();
            assertThat(attempt.invention().jobFee()).isEqualByComparingTo("0.04");
            assertThat(attempt.invention().sccSurcharge()).isEqualByComparingTo("0.016");
        });
        // and keeps the prices the attempt was bought with, which a refresh replaces in the project: the drone's two datacores
        // and its contract copy, but not the Accelerant, which was priced and not used, nor the hauler's blueprint, a source not used
        var prices = new java.util.HashMap<Integer, com.eveassist.industry.internal.project.costing.application.TraceDocumentV1.UnitPrice>();
        queries.trace(owner, id, 1).unitPrices().forEach(price -> prices.put(price.type(), price));
        assertThat(prices.get(4001).sell()).isEqualByComparingTo("100000");
        assertThat(prices.get(4001).buy()).isEqualByComparingTo("90000");
        assertThat(prices.get(4002).sell()).isEqualByComparingTo("50000");
        assertThat(prices.get(2022).sell()).isEqualByComparingTo("10");
        assertThat(prices.get(4001).asOf()).isNotNull();
        assertThat(prices).doesNotContainKeys(4101, 2001);
    }

    @Test
    void aResearchFacilityWhoseInventionIndexChangedSinceTheQuoteIsReported() {
        var owner = viewerFor(newSub());
        var lab = laboratory(owner);
        var id = quotedFreighter(owner, lab);
        jdbc.sql("UPDATE facility_index SET index_percent = 11 WHERE activity = 'invention' AND facility_id = "
                + "(SELECT id FROM facility WHERE public_id = :id)").param("id", lab.value()).update();

        var result = quoting.newVersionFrom(owner, new NewVersionCommand(id, 1, versionOf(owner, id)));

        assertThat(result.changedFacilities()).containsExactly(lab);
    }
}
