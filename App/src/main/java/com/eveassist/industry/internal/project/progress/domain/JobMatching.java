package com.eveassist.industry.internal.project.progress.domain;

import com.eveassist.industry.ProjectId;
import com.eveassist.sde.TypeId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Which project a job belongs to. The container it delivers to says so, else the one its blueprint came from, else what
 * the user decided before. Failing those, a job that is not yet delivered and makes something a live project needs waits
 * for a decision, and any other job is not kept.
 */
public final class JobMatching {

    /** ESI's activity id of manufacturing. */
    public static final int MANUFACTURING = 1;

    private JobMatching() {
    }

    /**
     * @param project        null when the job waits for a decision, or was rejected
     * @param assignedByUser whether the user's decision, and no container, says so
     */
    public record Match(ProjectId project, boolean assignedByUser, boolean rejected) {
    }

    /** What a job says that matching needs. */
    public record Job(int activityId, TypeId product, String status, Instant startDate, long outputLocationId,
            long blueprintLocationId) {
    }

    /** A project that is not archived, with the items it builds. */
    public record LiveProject(ProjectId id, Instant startedAt, Set<TypeId> built) {
    }

    /**
     * @param containers which live project holds each linked container
     * @param before     how the job is stored now, or null when it is not
     * @return how to store the job, or empty to not keep it
     */
    public static Optional<Match> of(Job job, Map<Long, ProjectId> containers, Match before, List<LiveProject> projects) {
        var holder = containers.get(job.outputLocationId());
        if (holder == null) {
            holder = containers.get(job.blueprintLocationId());
        }
        if (holder != null) {
            return Optional.of(new Match(holder, false, false));
        }
        if (before != null && before.assignedByUser()) {
            return Optional.of(before);
        }
        boolean running = !job.status().equals("delivered");
        boolean wanted = running && job.activityId() == MANUFACTURING && projects.stream()
                .anyMatch(project -> project.built().contains(job.product()) && job.startDate().isAfter(project.startedAt()));
        return wanted ? Optional.of(new Match(null, false, false)) : Optional.empty();
    }
}
