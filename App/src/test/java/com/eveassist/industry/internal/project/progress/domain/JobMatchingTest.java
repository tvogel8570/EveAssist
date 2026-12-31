package com.eveassist.industry.internal.project.progress.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eveassist.industry.ProjectId;
import com.eveassist.sde.TypeId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Which project a job belongs to, with job data as observed in the game: a container's item id as both locations. */
class JobMatchingTest {

    private static final long CONTAINER = 1_035_607_567_788L;
    private static final long OFFICE = 1_050_000_000_002L;
    private static final TypeId PART = new TypeId(2);
    private static final Instant STARTED = Instant.parse("2026-12-01T00:00:00Z");

    private static final ProjectId HOLDER = new ProjectId(UUID.randomUUID());
    private static final ProjectId OTHER = new ProjectId(UUID.randomUUID());
    private static final Map<Long, ProjectId> CONTAINERS = Map.of(CONTAINER, HOLDER);
    private static final List<JobMatching.LiveProject> PROJECTS =
            List.of(new JobMatching.LiveProject(OTHER, STARTED, Set.of(PART)));

    private static JobMatching.Job job(String status, int activity, long output, long blueprintLocation) {
        return new JobMatching.Job(activity, PART, status, STARTED.plusSeconds(3600), output, blueprintLocation);
    }

    @Test
    void theContainerDeliveredToDecidesAlsoOverTheUsersChoice() {
        var chosen = new JobMatching.Match(OTHER, true, false);

        assertThat(JobMatching.of(job("active", 1, CONTAINER, OFFICE), CONTAINERS, chosen, PROJECTS))
                .contains(new JobMatching.Match(HOLDER, false, false));
    }

    @Test
    void aJobDeliveringToTheHangarGoesByWhereItsBlueprintCameFrom() {
        assertThat(JobMatching.of(job("delivered", 1, OFFICE, CONTAINER), CONTAINERS, null, PROJECTS))
                .contains(new JobMatching.Match(HOLDER, false, false));
    }

    @Test
    void outsideEveryContainerWhatTheUserDecidedStays() {
        var rejected = new JobMatching.Match(null, true, true);

        assertThat(JobMatching.of(job("delivered", 1, OFFICE, OFFICE), CONTAINERS, rejected, PROJECTS)).contains(rejected);
    }

    @Test
    void aRunningJobThatMakesSomethingAProjectNeedsWaitsForADecision() {
        assertThat(JobMatching.of(job("active", 1, OFFICE, OFFICE), CONTAINERS, null, PROJECTS))
                .contains(new JobMatching.Match(null, false, false));
    }

    @Test
    void anUnmatchedJobIsNotKeptWhenDeliveredOrNotWanted() {
        assertThat(JobMatching.of(job("delivered", 1, OFFICE, OFFICE), CONTAINERS, null, PROJECTS)).isEmpty();
        assertThat(JobMatching.of(job("active", 8, OFFICE, OFFICE), CONTAINERS, null, PROJECTS)).isEmpty();
        assertThat(JobMatching.of(job("active", 1, OFFICE, OFFICE), CONTAINERS, null,
                List.of(new JobMatching.LiveProject(OTHER, STARTED.plusSeconds(7200), Set.of(PART))))).isEmpty();
        // one the container matched before, whose container was unlinked, is judged again
        assertThat(JobMatching.of(job("delivered", 1, OFFICE, OFFICE), CONTAINERS,
                new JobMatching.Match(HOLDER, false, false), PROJECTS)).isEmpty();
    }
}
