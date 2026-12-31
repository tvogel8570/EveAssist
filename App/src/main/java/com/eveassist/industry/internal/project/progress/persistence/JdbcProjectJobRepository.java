package com.eveassist.industry.internal.project.progress.persistence;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.progress.application.ProjectJobRepository;
import com.eveassist.industry.internal.project.progress.domain.StoredJob;
import com.eveassist.sde.TypeId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcProjectJobRepository implements ProjectJobRepository {

    private final JdbcClient jdbc;

    JdbcProjectJobRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<StoredJob> all(Viewer viewer) {
        return jdbc.sql("""
                SELECT j.*, p.public_id AS project FROM project_job j LEFT JOIN project p ON p.id = j.project_id
                WHERE j.owner_account_id = :owner ORDER BY j.job_id
                """)
                .param("owner", viewer.accountId().value())
                .query((rs, row) -> job(rs))
                .list();
    }

    @Override
    public void save(Viewer viewer, StoredJob job) {
        // the project is found among the viewer's own, so another account's id stores no project
        jdbc.sql("""
                INSERT INTO project_job (owner_account_id, job_id, eve_corporation_id, project_id, assigned_by_user,
                    rejected, activity_id, blueprint_item_id, blueprint_type_id, product_type_id, runs, successful_runs,
                    status, start_date, end_date, completed_date, facility_id, output_location_id, blueprint_location_id,
                    installer_character_id)
                VALUES (:owner, :job, :corporation,
                    (SELECT p.id FROM project p WHERE p.public_id = :project AND p.owner_account_id = :owner),
                    :byUser, :rejected, :activity, :blueprintItem, :blueprint, :product, :runs, :successful, :status,
                    :start, :end, :completed, :facility, :output, :blueprintLocation, :installer)
                ON CONFLICT (owner_account_id, job_id) DO UPDATE SET project_id = excluded.project_id,
                    assigned_by_user = excluded.assigned_by_user, rejected = excluded.rejected, runs = excluded.runs,
                    successful_runs = excluded.successful_runs, status = excluded.status,
                    start_date = excluded.start_date, end_date = excluded.end_date,
                    completed_date = excluded.completed_date, facility_id = excluded.facility_id,
                    output_location_id = excluded.output_location_id
                """)
                .param("owner", viewer.accountId().value()).param("job", job.jobId())
                .param("corporation", job.eveCorporationId())
                .param("project", job.project() == null ? null : job.project().value(), Types.OTHER)
                .param("byUser", job.assignedByUser()).param("rejected", job.rejected())
                .param("activity", job.activityId()).param("blueprintItem", job.blueprintItemId())
                .param("blueprint", job.blueprint().value())
                .param("product", job.product() == null ? null : job.product().value(), Types.INTEGER)
                .param("runs", job.runs()).param("successful", job.successfulRuns(), Types.INTEGER)
                .param("status", job.status())
                .param("start", time(job.startDate())).param("end", time(job.endDate()))
                .param("completed", time(job.completedDate()), Types.TIMESTAMP)
                .param("facility", job.facilityId()).param("output", job.outputLocationId())
                .param("blueprintLocation", job.blueprintLocationId())
                .param("installer", job.installer(), Types.BIGINT)
                .update();
    }

    @Override
    public void delete(Viewer viewer, long jobId) {
        jdbc.sql("DELETE FROM project_job WHERE owner_account_id = :owner AND job_id = :job")
                .param("owner", viewer.accountId().value()).param("job", jobId).update();
    }

    @Override
    public boolean everRead(Viewer viewer, long eveCorporationId) {
        return jdbc.sql("""
                SELECT count(*) FROM industry_job_fetch
                WHERE owner_account_id = :owner AND eve_corporation_id = :corporation AND fetched_at IS NOT NULL
                """)
                .param("owner", viewer.accountId().value()).param("corporation", eveCorporationId)
                .query(Long.class).single() > 0;
    }

    @Override
    public void recordRead(Viewer viewer, long eveCorporationId, Instant fetchedAt, Instant dataAt) {
        jdbc.sql("""
                INSERT INTO industry_job_fetch (owner_account_id, eve_corporation_id, fetched_at, data_at)
                VALUES (:owner, :corporation, :fetched, :data)
                ON CONFLICT (owner_account_id, eve_corporation_id) DO UPDATE SET fetched_at = excluded.fetched_at,
                    data_at = COALESCE(excluded.data_at, industry_job_fetch.data_at), problem = NULL
                """)
                .param("owner", viewer.accountId().value()).param("corporation", eveCorporationId)
                .param("fetched", time(fetchedAt)).param("data", time(dataAt), Types.TIMESTAMP)
                .update();
    }

    @Override
    public Instant oldestData(Viewer viewer) {
        return jdbc.sql("SELECT min(data_at) AS oldest FROM industry_job_fetch WHERE owner_account_id = :owner")
                .param("owner", viewer.accountId().value())
                .query((rs, row) -> java.util.Optional.ofNullable(rs.getTimestamp("oldest")).map(Timestamp::toInstant))
                .single().orElse(null);
    }

    @Override
    public void recordFailure(Viewer viewer, long eveCorporationId, String problem) {
        jdbc.sql("""
                INSERT INTO industry_job_fetch (owner_account_id, eve_corporation_id, problem)
                VALUES (:owner, :corporation, :problem)
                ON CONFLICT (owner_account_id, eve_corporation_id) DO UPDATE SET problem = excluded.problem
                """)
                .param("owner", viewer.accountId().value()).param("corporation", eveCorporationId)
                .param("problem", problem).update();
    }

    private static Timestamp time(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static StoredJob job(ResultSet rs) throws SQLException {
        var project = rs.getObject("project", UUID.class);
        var product = rs.getObject("product_type_id", Integer.class);
        var completed = rs.getTimestamp("completed_date");
        return new StoredJob(rs.getLong("job_id"), rs.getLong("eve_corporation_id"),
                project == null ? null : new ProjectId(project), rs.getBoolean("assigned_by_user"),
                rs.getBoolean("rejected"), rs.getInt("activity_id"), rs.getLong("blueprint_item_id"),
                new TypeId(rs.getInt("blueprint_type_id")), product == null ? null : new TypeId(product),
                rs.getInt("runs"), rs.getObject("successful_runs", Integer.class), rs.getString("status"),
                rs.getTimestamp("start_date").toInstant(), rs.getTimestamp("end_date").toInstant(),
                completed == null ? null : completed.toInstant(), rs.getLong("facility_id"),
                rs.getLong("output_location_id"), rs.getLong("blueprint_location_id"),
                rs.getObject("installer_character_id", Long.class));
    }
}
