package com.eveassist.industry.internal.project.progress.domain;

import com.eveassist.industry.ProjectId;
import com.eveassist.sde.TypeId;
import java.time.Instant;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * A corporation industry job as it is kept.
 *
 * @param project        the project it belongs to, or null when it waits for a decision or was rejected
 * @param assignedByUser the user said which project, or that it is none, and no container did
 * @param rejected       the user said it is not a project job
 * @param product        what it makes, copies or invents, or null
 * @param installer      the character who installed it when that is one of the account's own, else null
 */
@ValueObject
public record StoredJob(long jobId, long eveCorporationId, ProjectId project, boolean assignedByUser, boolean rejected,
        int activityId, long blueprintItemId, TypeId blueprint, TypeId product, int runs, Integer successfulRuns,
        String status, Instant startDate, Instant endDate, Instant completedDate, long facilityId, long outputLocationId,
        long blueprintLocationId, Long installer) {
}
