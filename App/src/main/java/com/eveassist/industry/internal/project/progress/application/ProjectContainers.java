package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.facility.application.FacilityEditing;
import com.eveassist.industry.internal.facility.application.FacilityQueries;
import com.eveassist.industry.internal.project.application.ProjectNotFoundException;
import com.eveassist.industry.internal.project.application.ProjectRepository;
import com.eveassist.inventory.CorporationStock;
import com.eveassist.inventory.StockContainer;
import com.eveassist.inventory.StockItem;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The containers whose contents are a project's stock. A Quoted project may link and unlink too: it changes no costing. */
@Service
@Transactional
public class ProjectContainers {

    private final ProjectRepository projects;
    private final ProjectContainerRepository links;
    private final CorporationStock stock;
    private final FacilityQueries facilities;
    private final FacilityEditing facilityEditing;
    private final JobFetcher jobFetcher;

    ProjectContainers(ProjectRepository projects, ProjectContainerRepository links, CorporationStock stock,
            FacilityQueries facilities, FacilityEditing facilityEditing, JobFetcher jobFetcher) {
        this.jobFetcher = jobFetcher;
        this.projects = projects;
        this.links = links;
        this.stock = stock;
        this.facilities = facilities;
        this.facilityEditing = facilityEditing;
    }

    /** Every container of the viewer's corporations, with who holds it. */
    @Transactional(readOnly = true)
    public List<ContainerChoice> available(Viewer viewer) {
        var held = links.held(viewer);
        var found = stock.containers(viewer);
        var kinds = stock.contents(viewer, found.stream().map(StockContainer::itemId).toList()).stream()
                .collect(Collectors.groupingBy(StockItem::containerItemId, Collectors.counting()));
        return found.stream().map(container -> {
            var holder = held.get(container.itemId());
            return new ContainerChoice(container, holder == null ? null : holder.name(),
                    kinds.getOrDefault(container.itemId(), 0L).intValue(),
                    !facilities.at(viewer, container.placeId()).isEmpty());
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<LinkedContainer> linked(Viewer viewer, ProjectId project) {
        requireProject(viewer, project);
        var found = stock.containers(viewer).stream()
                .collect(Collectors.toMap(StockContainer::itemId, Function.identity(), (first, second) -> first));
        return links.of(viewer, project).stream()
                .map(link -> new LinkedContainer(link.eveCorporationId(), link.itemId(), found.get(link.itemId())))
                .toList();
    }

    /**
     * @param facility which of the viewer's facilities is where the container is, or null to leave that unsaid
     * @throws ContainerNotFoundException when the viewer's corporations have no such container
     * @throws ContainerTakenException    when another live project holds it
     */
    public void link(Viewer viewer, ProjectId project, long itemId, FacilityId facility) {
        requireProject(viewer, project);
        var container = stock.containers(viewer).stream().filter(c -> c.itemId() == itemId).findFirst()
                .orElseThrow(ContainerNotFoundException::new);
        links.add(viewer, project, container.eveCorporationId(), itemId);
        // jobs that matched nothing were not kept, and may match this container
        jobFetcher.forget(viewer);
        if (facility != null) {
            facilityEditing.locate(viewer, facility, container.placeId());
        }
    }

    public void unlink(Viewer viewer, ProjectId project, long itemId) {
        requireProject(viewer, project);
        links.remove(viewer, project, itemId);
        jobFetcher.forget(viewer);
    }

    private void requireProject(Viewer viewer, ProjectId project) {
        if (projects.meta(viewer, project).isEmpty()) {
            throw new ProjectNotFoundException();
        }
    }
}
