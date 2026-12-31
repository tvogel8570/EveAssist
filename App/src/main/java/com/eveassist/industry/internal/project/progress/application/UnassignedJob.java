package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.industry.ProjectId;
import java.time.Instant;
import java.util.List;

/**
 * A job waiting for the user to say which project it is for.
 *
 * @param installer the account's own character who installed it, or null for another member
 * @param suggested the newest project that needs what it makes and had started when it did, or null
 */
public record UnassignedJob(long jobId, String name, int runs, long units, String status, Instant endDate,
        String installer, ProjectId suggested, List<Choice> choices) {

    public record Choice(ProjectId id, String name) {
    }
}
