package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.characters.DirectorHistory;
import com.eveassist.characters.Feature;
import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.esi.CorporationJob;
import com.eveassist.esi.EsiClient;
import com.eveassist.esi.EsiResult;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.application.ProjectRecipes;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.progress.domain.JobMatching;
import com.eveassist.industry.internal.project.progress.domain.StoredJob;
import com.eveassist.logging.LogContext;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads the jobs of the viewer's corporations through a Director, in the background, one run for each account, and keeps
 * those that {@link JobMatching} says to. It runs only for a signed-in user who opens or refreshes a project's progress.
 */
@Component
public class JobFetcher {

    private static final Logger log = LoggerFactory.getLogger(JobFetcher.class);

    /** How long ESI keeps a corporation's jobs: a copy was made this long before it expires. */
    private static final Duration JOBS_CACHED_FOR = Duration.ofMinutes(5);

    private static final String ROUTE = "jobs";

    private final LinkedCharacters linked;
    private final EsiClient esi;
    private final ProjectJobRepository jobs;
    private final ProjectContainerRepository links;
    private final ProjectRepository projects;
    private final ProjectRecipes recipes;
    private final SdeService sde;
    private final DirectorHistory directorHistory;
    private final Clock clock;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();

    JobFetcher(LinkedCharacters linked, EsiClient esi, ProjectJobRepository jobs, ProjectContainerRepository links,
            ProjectRepository projects, ProjectRecipes recipes, SdeService sde, DirectorHistory directorHistory,
            Clock clock) {
        this.linked = linked;
        this.esi = esi;
        this.jobs = jobs;
        this.links = links;
        this.projects = projects;
        this.recipes = recipes;
        this.sde = sde;
        this.directorHistory = directorHistory;
        this.clock = clock;
    }

    /** Whether the viewer's account has the Corporation industry jobs feature on. */
    public boolean enabled(Viewer viewer) {
        return linked.featuresOn(viewer).contains(Feature.CORPORATION_JOBS);
    }

    /** Queues a read for the viewer's account and returns at once. */
    public void refresh(Viewer viewer, boolean retryFailedDirectors) {
        var account = viewer.accountId().value();
        if (!enabled(viewer) || !running.add(account)) {
            return;
        }
        executor.execute(() -> {
            try (var ignored = LogContext.startRun(LogContext.Task.CORPORATION_FETCH)) {
                try {
                    run(viewer, retryFailedDirectors);
                } catch (RuntimeException e) {
                    log.warn("Reading the corporation jobs of an account failed: {}", e.getClass().getSimpleName());
                } finally {
                    running.remove(account);
                }
            }
        });
    }

    public boolean running(Viewer viewer) {
        return running.contains(viewer.accountId().value());
    }

    /** Makes the next read take the whole list again, for when a link or a product changes what a job can match. */
    public void forget(Viewer viewer) {
        linked.of(viewer).stream().map(LinkedCharacter::eveCorporationId).filter(Objects::nonNull).distinct()
                .forEach(esi::forgetCorporationJobs);
    }

    private void run(Viewer viewer, boolean retryFailedDirectors) {
        var account = viewer.accountId().value();
        var characters = linked.of(viewer);
        var own = characters.stream().map(LinkedCharacter::eveCharacterId).collect(Collectors.toSet());
        var directors = characters.stream()
                .filter(c -> c.eveCorporationId() != null && Boolean.TRUE.equals(c.director())
                        && !c.needsReauthorization() && c.scopes().contains(EsiClient.CORPORATION_JOBS_SCOPE))
                .collect(Collectors.groupingBy(LinkedCharacter::eveCorporationId, LinkedHashMap::new,
                        Collectors.toList()));
        directors.forEach((corporation, candidates) -> {
            if (retryFailedDirectors) {
                directorHistory.forgetFailures(account, corporation, ROUTE);
            }
            read(viewer, corporation, candidates, own);
        });
    }

    private void read(Viewer viewer, long corporation, List<LinkedCharacter> candidates, Set<Long> ownCharacters) {
        var account = viewer.accountId().value();
        var failedBefore = new ArrayList<LinkedCharacter>();
        String problem = null;
        for (var director : directorHistory.order(account, corporation, ROUTE, candidates)) {
            var result = esi.corporationJobs(corporation, director.eveCharacterId());
            if (result.outcome() == EsiResult.Outcome.UNCHANGED && !jobs.everRead(viewer, corporation)) {
                // "unchanged" with nothing ever stored is an ETag that outlived the rows
                esi.forgetCorporationJobs(corporation);
                result = esi.corporationJobs(corporation, director.eveCharacterId());
            }
            if (result.outcome() == EsiResult.Outcome.FAILED) {
                failedBefore.add(director);
                problem = result.problem();
                continue;
            }
            if (result.outcome() == EsiResult.Outcome.UPDATED) {
                store(viewer, corporation, result.data(), ownCharacters);
            }
            jobs.recordRead(viewer, corporation, clock.instant(),
                    result.expires() == null ? null : result.expires().minus(JOBS_CACHED_FOR));
            directorHistory.worked(account, corporation, ROUTE, director, failedBefore);
            return;
        }
        if (problem != null) {
            jobs.recordFailure(viewer, corporation, problem);
            log.warn("{}", EsiResult.failureLine("jobs of corporation " + corporation, problem));
        }
    }

    private void store(Viewer viewer, long corporation, List<CorporationJob> answer, Set<Long> ownCharacters) {
        var containers = links.held(viewer).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().project()));
        var overviews = projects.overviews(viewer, sde.version(), true);
        var archived = overviews.stream().filter(p -> p.archived()).map(p -> p.id()).collect(Collectors.toSet());
        var live = overviews.stream().filter(p -> !p.archived())
                .map(p -> new JobMatching.LiveProject(p.id(),
                        projects.meta(viewer, p.id()).orElseThrow().createdAt(), built(viewer, p.id())))
                .toList();
        var kept = jobs.all(viewer).stream().collect(Collectors.toMap(StoredJob::jobId, job -> job));
        for (var job : answer) {
            var before = kept.get(job.jobId());
            if (job.status().equals("cancelled") || job.status().equals("reverted")) {
                if (before != null) {
                    jobs.delete(viewer, job.jobId());
                }
                continue;
            }
            // an archived project keeps its jobs as they are: it holds no containers to match them by
            if (before != null && before.project() != null && archived.contains(before.project())) {
                continue;
            }
            var product = job.productTypeId() == null ? null : new TypeId(job.productTypeId());
            var match = JobMatching.of(
                    new JobMatching.Job(job.activityId(), product, job.status(), job.startDate(),
                            job.outputLocationId(), job.blueprintLocationId()),
                    containers,
                    before == null ? null
                            : new JobMatching.Match(before.project(), before.assignedByUser(), before.rejected()),
                    live);
            if (match.isEmpty()) {
                if (before != null) {
                    jobs.delete(viewer, job.jobId());
                }
                continue;
            }
            jobs.save(viewer, new StoredJob(job.jobId(), corporation, match.get().project(),
                    match.get().assignedByUser(), match.get().rejected(), job.activityId(), job.blueprintId(),
                    new TypeId(job.blueprintTypeId()), product, job.runs(), job.successfulRuns(), job.status(),
                    job.startDate(), job.endDate(), job.completedDate(), job.facilityId(), job.outputLocationId(),
                    job.blueprintLocationId(),
                    ownCharacters.contains(job.installerId()) ? job.installerId() : null));
        }
    }

    private Set<TypeId> built(Viewer viewer, ProjectId id) {
        var project = projects.find(viewer, id).orElseThrow();
        return project.products().isEmpty() ? Set.of() : recipes.builtItems(project);
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
