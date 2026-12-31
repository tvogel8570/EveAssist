package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.application.ProjectNotFoundException;
import com.eveassist.industry.internal.project.application.ProjectOverview;
import com.eveassist.industry.internal.project.application.ProjectRecipes;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.industry.internal.project.progress.domain.StoredJob;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The jobs no container gave a project, and what the user decides about them. */
@Service
@Transactional
public class ProjectJobs {

    private final ProjectJobRepository jobs;
    private final ProjectRepository projects;
    private final ProjectRecipes recipes;
    private final LinkedCharacters linked;
    private final SdeService sde;

    ProjectJobs(ProjectJobRepository jobs, ProjectRepository projects, ProjectRecipes recipes, LinkedCharacters linked,
            SdeService sde) {
        this.jobs = jobs;
        this.projects = projects;
        this.recipes = recipes;
        this.linked = linked;
        this.sde = sde;
    }

    /** The jobs waiting for a decision, soonest to end first, each with the projects that need what it makes. */
    @Transactional(readOnly = true)
    public List<UnassignedJob> unassigned(Viewer viewer) {
        var waiting = jobs.all(viewer).stream()
                .filter(job -> job.project() == null && !job.rejected() && !job.status().equals("delivered")).toList();
        if (waiting.isEmpty()) {
            return List.of();
        }
        var live = projects.overviews(viewer, sde.version(), false);
        Map<ProjectId, Set<TypeId>> built = live.stream().collect(Collectors.toMap(ProjectOverview::id, overview -> {
            var project = projects.find(viewer, overview.id()).orElseThrow();
            return project.products().isEmpty() ? Set.<TypeId>of() : recipes.builtItems(project);
        }));
        var names = names(viewer);
        return waiting.stream().sorted(Comparator.comparing(StoredJob::endDate)).map(job -> {
            var choices = live.stream().filter(p -> built.get(p.id()).contains(job.product()))
                    .map(p -> new UnassignedJob.Choice(p.id(), p.name())).toList();
            // the newest project that had started when the job did
            var suggested = choices.stream()
                    .map(choice -> Map.entry(choice.id(), projects.meta(viewer, choice.id()).orElseThrow().createdAt()))
                    .filter(entry -> job.startDate().isAfter(entry.getValue()))
                    .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
            var units = job.runs() * (long) recipes.recipeFor(job.product()).map(r -> r.unitsPerRun()).orElse(1);
            return new UnassignedJob(job.jobId(), recipes.name(job.product()), job.runs(), units, job.status(),
                    job.endDate(), job.installer() == null ? null : names.get(job.installer()), suggested, choices);
        }).toList();
    }

    /** The project's jobs: those still running first, soonest to end first, then the delivered ones, newest first. */
    @Transactional(readOnly = true)
    public List<JobRow> of(Viewer viewer, ProjectId project) {
        var names = names(viewer);
        Comparator<StoredJob> running = Comparator.comparing(job -> job.status().equals("delivered"));
        return jobs.all(viewer).stream().filter(job -> project.equals(job.project()))
                .sorted(running.thenComparing(job -> job.status().equals("delivered")
                        ? -delivered(job).getEpochSecond() : job.endDate().getEpochSecond()))
                .map(job -> new JobRow(recipes.name(job.product() == null ? job.blueprint() : job.product()),
                        job.activityId(), job.runs(), job.status(),
                        job.status().equals("delivered") ? delivered(job) : job.endDate(),
                        job.installer() == null ? null : names.get(job.installer())))
                .toList();
    }

    private static Instant delivered(StoredJob job) {
        return job.completedDate() == null ? job.endDate() : job.completedDate();
    }

    private Map<Long, String> names(Viewer viewer) {
        return linked.of(viewer).stream().collect(
                Collectors.toMap(LinkedCharacter::eveCharacterId, LinkedCharacter::name, (first, second) -> first));
    }

    public void assign(Viewer viewer, long jobId, ProjectId project) {
        if (projects.meta(viewer, project).isEmpty()) {
            throw new ProjectNotFoundException();
        }
        decide(viewer, jobId, project, true, false);
    }

    /** Marks the job as not a project job. */
    public void reject(Viewer viewer, long jobId) {
        decide(viewer, jobId, null, true, true);
    }

    /** Leaves the job waiting for a decision again. */
    public void undo(Viewer viewer, long jobId) {
        decide(viewer, jobId, null, false, false);
    }

    private void decide(Viewer viewer, long jobId, ProjectId project, boolean byUser, boolean rejected) {
        var job = jobs.all(viewer).stream().filter(j -> j.jobId() == jobId).findFirst()
                .orElseThrow(JobNotFoundException::new);
        jobs.save(viewer, new StoredJob(job.jobId(), job.eveCorporationId(), project, byUser, rejected, job.activityId(),
                job.blueprintItemId(), job.blueprint(), job.product(), job.runs(), job.successfulRuns(), job.status(),
                job.startDate(), job.endDate(), job.completedDate(), job.facilityId(), job.outputLocationId(),
                job.blueprintLocationId(), job.installer()));
    }
}
