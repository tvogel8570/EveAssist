package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.ProjectId;
import java.util.List;
import java.util.Map;

/** Which containers each project's stock is in. Every method is limited to the viewer's projects. */
public interface ProjectContainerRepository {

    /** A project's link to a container. {@code live} is false while the project is archived. */
    record Link(long eveCorporationId, long itemId, boolean live) {
    }

    /** The project that holds a container. */
    record Holder(ProjectId project, String name) {
    }

    List<Link> of(Viewer viewer, ProjectId project);

    /** The containers a live project holds, by item id. */
    Map<Long, Holder> held(Viewer viewer);

    /**
     * Links the container to the project, live unless the project is archived. Does nothing when the project already has
     * it or is not the viewer's.
     *
     * @throws ContainerTakenException when another live project holds it
     */
    void add(Viewer viewer, ProjectId project, long eveCorporationId, long itemId);

    void remove(Viewer viewer, ProjectId project, long itemId);

    /** Frees the project's containers for other projects, keeping the links. */
    void release(Viewer viewer, ProjectId project);

    /** Takes the project's containers back, dropping the links whose container another project now holds. Returns how many. */
    int reclaim(Viewer viewer, ProjectId project);
}
