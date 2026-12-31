package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.internal.project.progress.domain.StoredJob;
import java.time.Instant;
import java.util.List;

/** The kept jobs and the state of each jobs read. Every method is limited to the viewer's account. */
public interface ProjectJobRepository {

    /** Every job kept for the account. */
    List<StoredJob> all(Viewer viewer);

    /** Stores the job, replacing what was kept of it. */
    void save(Viewer viewer, StoredJob job);

    void delete(Viewer viewer, long jobId);

    /** Whether the corporation's jobs were ever read and stored. */
    boolean everRead(Viewer viewer, long eveCorporationId);

    /** A read that gave an answer. A null {@code dataAt} keeps the one stored: it is the same copy, and no newer. */
    void recordRead(Viewer viewer, long eveCorporationId, Instant fetchedAt, Instant dataAt);

    /** The oldest time of the job data among the corporations read, or null. */
    Instant oldestData(Viewer viewer);

    void recordFailure(Viewer viewer, long eveCorporationId, String problem);
}
