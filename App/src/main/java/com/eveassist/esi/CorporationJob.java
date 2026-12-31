package com.eveassist.esi;

import java.time.Instant;

/**
 * One industry job of a corporation, as ESI lists it. Who completed it, what it cost and its chance are not read.
 *
 * @param installerId    the character who installed it
 * @param facilityId     the station or structure it runs in
 * @param locationId     ESI's "location for the industry facility"
 * @param productTypeId  what it makes, copies or invents, or null for research
 * @param successfulRuns the runs that succeeded, which an invention job can have fewer of than {@code runs}; null until known
 * @param status         as ESI says it: active, cancelled, delivered, paused, ready or reverted
 * @param completedDate  when it was delivered or cancelled, or null
 */
public record CorporationJob(long jobId, long installerId, long facilityId, long locationId, int activityId,
        long blueprintId, int blueprintTypeId, long blueprintLocationId, long outputLocationId, Integer productTypeId,
        int runs, Integer successfulRuns, String status, Instant startDate, Instant endDate, Instant completedDate) {
}
