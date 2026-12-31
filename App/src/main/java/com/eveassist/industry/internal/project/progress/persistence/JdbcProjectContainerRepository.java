package com.eveassist.industry.internal.project.progress.persistence;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.project.progress.application.ContainerTakenException;
import com.eveassist.industry.internal.project.progress.application.ProjectContainerRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcProjectContainerRepository implements ProjectContainerRepository {

    /** The viewer's project with this public id, for a statement that changes its links. */
    private static final String PROJECT = """
            (SELECT p.id FROM project p WHERE p.public_id = :project AND p.owner_account_id = :owner)""";

    private final JdbcClient jdbc;

    JdbcProjectContainerRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Link> of(Viewer viewer, ProjectId project) {
        return jdbc.sql("""
                SELECT c.eve_corporation_id, c.container_item_id, c.live FROM project_container c
                WHERE c.project_id = %s ORDER BY c.container_item_id
                """.formatted(PROJECT))
                .param("project", project.value()).param("owner", viewer.accountId().value())
                .query((rs, row) -> new Link(rs.getLong("eve_corporation_id"), rs.getLong("container_item_id"),
                        rs.getBoolean("live")))
                .list();
    }

    @Override
    public Map<Long, Holder> held(Viewer viewer) {
        var held = new HashMap<Long, Holder>();
        jdbc.sql("""
                SELECT c.container_item_id, p.public_id, p.name FROM project_container c
                JOIN project p ON p.id = c.project_id
                WHERE c.owner_account_id = :owner AND c.live
                """)
                .param("owner", viewer.accountId().value())
                .query((rs, row) -> held.put(rs.getLong("container_item_id"),
                        new Holder(new ProjectId(rs.getObject("public_id", UUID.class)), rs.getString("name"))))
                .list();
        return held;
    }

    @Override
    public void add(Viewer viewer, ProjectId project, long eveCorporationId, long itemId) {
        try {
            jdbc.sql("""
                    INSERT INTO project_container (project_id, owner_account_id, eve_corporation_id, container_item_id, live)
                    SELECT p.id, p.owner_account_id, :corporation, :item, p.archived_at IS NULL FROM project p
                    WHERE p.public_id = :project AND p.owner_account_id = :owner
                    ON CONFLICT (project_id, container_item_id) DO NOTHING
                    """)
                    .param("corporation", eveCorporationId).param("item", itemId)
                    .param("project", project.value()).param("owner", viewer.accountId().value())
                    .update();
        } catch (DuplicateKeyException taken) {
            throw new ContainerTakenException();
        }
    }

    @Override
    public void remove(Viewer viewer, ProjectId project, long itemId) {
        jdbc.sql("DELETE FROM project_container WHERE container_item_id = :item AND project_id = " + PROJECT)
                .param("item", itemId).param("project", project.value()).param("owner", viewer.accountId().value())
                .update();
    }

    @Override
    public void release(Viewer viewer, ProjectId project) {
        jdbc.sql("UPDATE project_container SET live = false WHERE project_id = " + PROJECT)
                .param("project", project.value()).param("owner", viewer.accountId().value())
                .update();
    }

    @Override
    public int reclaim(Viewer viewer, ProjectId project) {
        var dropped = jdbc.sql("""
                DELETE FROM project_container c WHERE c.project_id = %s AND NOT c.live
                  AND EXISTS (SELECT 1 FROM project_container o WHERE o.owner_account_id = c.owner_account_id
                              AND o.container_item_id = c.container_item_id AND o.live)
                """.formatted(PROJECT))
                .param("project", project.value()).param("owner", viewer.accountId().value())
                .update();
        jdbc.sql("UPDATE project_container SET live = true WHERE project_id = " + PROJECT)
                .param("project", project.value()).param("owner", viewer.accountId().value())
                .update();
        return dropped;
    }
}
