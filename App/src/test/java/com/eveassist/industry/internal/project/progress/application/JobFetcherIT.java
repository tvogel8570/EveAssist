package com.eveassist.industry.internal.project.progress.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.IntegrationTest;
import com.eveassist.characters.Feature;
import com.eveassist.esi.CorporationJob;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.application.AddProjectProductCommand;
import com.eveassist.industry.internal.project.application.ProjectEditing;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.progress.domain.StoredJob;
import com.eveassist.sde.TypeId;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Reading a corporation's jobs and keeping those that belong to a project, against a fake ESI and the real database. */
class JobFetcherIT extends IntegrationTest {

    private static final long CONTAINER = 1_035_607_567_788L;
    private static final long OFFICE = 1_050_000_000_002L;
    private static final long STATION = 60003760L;

    @Autowired
    JobFetcher fetcher;

    @Autowired
    ProjectJobRepository jobs;

    @Autowired
    ProjectContainerRepository links;

    @Autowired
    ProjectRepository projects;

    @Autowired
    ProjectEditing editing;

    @Autowired
    JdbcClient jdbc;

    private record Setup(Viewer viewer, ProjectId project, long corporation, long director) {
    }

    /** A Director with the jobs feature, and a project of three haulers whose container is linked. */
    private Setup setup() {
        var viewer = viewerFor(newSub());
        var account = viewer.accountId().value();
        for (var feature : new Feature[] {Feature.INVENTORY, Feature.CORPORATION_ASSETS, Feature.CORPORATION_BLUEPRINTS,
                Feature.CORPORATION_JOBS}) {
            jdbc.sql("INSERT INTO account_feature (owner_account_id, feature) VALUES (:owner, :feature)")
                    .param("owner", account).param("feature", feature.name()).update();
        }
        var director = 2_000_000_000L + ThreadLocalRandom.current().nextInt(1_000_000_000);
        var corporation = 98_000_000L + ThreadLocalRandom.current().nextInt(1_000_000);
        var character = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO character (public_id, owner_account_id, eve_character_id, name, owner_hash, scopes, state)
                VALUES (:id, :owner, :eve, 'The Director', 'hash', :scopes, 'ACTIVE')
                """)
                .param("id", character).param("owner", account).param("eve", director)
                .param("scopes", new String[] {"esi-industry.read_corporation_jobs.v1"}).update();
        jdbc.sql("""
                INSERT INTO character_corporation (character_id, eve_corporation_id, director, checked_at,
                    corporation_checked_at)
                VALUES (:id, :corporation, true, now(), now())
                """).param("id", character).param("corporation", corporation).update();
        var project = projects.create(viewer, "Haulers", null);
        editing.addProduct(viewer, new AddProjectProductCommand(project, new TypeId(1001), 3,
                projects.find(viewer, project).orElseThrow().version()));
        links.add(viewer, project, corporation, CONTAINER);
        return new Setup(viewer, project, corporation, director);
    }

    private static CorporationJob job(long id, long installer, int product, String status, long location) {
        var start = Instant.now().plus(1, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        return new CorporationJob(id, installer, STATION, STATION, 1, 5_000 + id, 2001, location, location, product, 2,
                null, status, start, start.plus(1, ChronoUnit.HOURS), null);
    }

    private void read(Setup setup) throws InterruptedException {
        fetcher.refresh(setup.viewer(), false);
        for (int i = 0; i < 200 && fetcher.running(setup.viewer()); i++) {
            Thread.sleep(25);
        }
        assertThat(fetcher.running(setup.viewer())).isFalse();
    }

    @Test
    void jobsOfTheContainerAreKeptAndOthersOnlyWhileTheyWaitForADecision() throws Exception {
        var setup = setup();
        esi.corporationJobsOf(setup.corporation(), List.of(
                job(1, setup.director(), 1001, "active", CONTAINER),
                job(2, 90000009L, 1001, "active", OFFICE),
                job(3, 90000009L, 34, "active", OFFICE),
                job(4, 90000009L, 1001, "delivered", OFFICE)));

        read(setup);

        assertThat(jobs.all(setup.viewer())).extracting(StoredJob::jobId, StoredJob::project, StoredJob::installer)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1L, setup.project(), setup.director()),
                        // another member's job waits for a decision, and who installed it is not kept
                        org.assertj.core.groups.Tuple.tuple(2L, null, null));
    }

    @Test
    void aCancelledJobIsForgotten() throws Exception {
        var setup = setup();
        esi.corporationJobsOf(setup.corporation(), List.of(job(1, setup.director(), 1001, "active", CONTAINER)));
        read(setup);

        esi.corporationJobsOf(setup.corporation(), List.of(job(1, setup.director(), 1001, "cancelled", CONTAINER)));
        read(setup);

        assertThat(jobs.all(setup.viewer())).isEmpty();
    }

    @Test
    void afterALinkAnUnchangedListStillGivesTheJobs() throws Exception {
        var setup = setup();
        links.remove(setup.viewer(), setup.project(), CONTAINER);
        esi.corporationJobsOf(setup.corporation(), List.of(job(1, setup.director(), 34, "active", CONTAINER)));
        read(setup);
        assertThat(jobs.all(setup.viewer())).isEmpty();

        links.add(setup.viewer(), setup.project(), setup.corporation(), CONTAINER);
        // what linking does: without it ESI answers "unchanged", and there is nothing to match
        read(setup);
        assertThat(jobs.all(setup.viewer())).isEmpty();
        fetcher.forget(setup.viewer());
        read(setup);

        assertThat(jobs.all(setup.viewer())).extracting(StoredJob::project).containsExactly(setup.project());
    }

    @Test
    void anotherAccountSeesNoneOfTheJobs() throws Exception {
        var setup = setup();
        esi.corporationJobsOf(setup.corporation(), List.of(job(1, setup.director(), 1001, "active", CONTAINER)));
        read(setup);

        assertThat(jobs.all(viewerFor(newSub()))).isEmpty();
    }

    @Test
    void withTheFeatureOffNothingIsAsked() throws Exception {
        var setup = setup();
        jdbc.sql("DELETE FROM account_feature WHERE owner_account_id = :owner AND feature = 'CORPORATION_JOBS'")
                .param("owner", setup.viewer().accountId().value()).update();

        read(setup);

        assertThat(esi.jobsAsked(setup.corporation())).isZero();
    }
}
