package com.eveassist.industry.internal.project.progress.web;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.ProjectId;
import com.eveassist.industry.internal.facility.application.FacilityListing;
import com.eveassist.industry.internal.facility.application.FacilityNotFoundException;
import com.eveassist.industry.internal.facility.application.FacilityOverview;
import com.eveassist.industry.internal.facility.application.FacilityQueries;
import com.eveassist.industry.internal.project.application.ProjectEntry;
import com.eveassist.industry.internal.project.application.ProjectNotFoundException;
import com.eveassist.industry.internal.project.progress.application.ContainerChoice;
import com.eveassist.industry.internal.project.progress.application.ContainerNotFoundException;
import com.eveassist.industry.internal.project.progress.application.ContainerTakenException;
import com.eveassist.industry.internal.project.progress.application.JobNotFoundException;
import com.eveassist.industry.internal.project.progress.application.LinkedContainer;
import com.eveassist.industry.internal.project.progress.application.ProjectContainers;
import com.eveassist.industry.internal.project.progress.application.ProjectJobs;
import com.eveassist.industry.internal.project.progress.application.ProgressRow;
import com.eveassist.industry.internal.project.progress.application.ProgressView;
import com.eveassist.industry.internal.project.progress.application.ProjectProgressQueries;
import com.eveassist.industry.internal.project.costing.domain.ProjectWarning;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * A project's progress: its containers, what is left to build and to buy, and where else missing items are held (design B
 * of the mockup {@code project-progress-page.html}, chosen by the developer on 2026-12-30). Opening it queues a read of the
 * corporation's assets; while one runs, the page asks {@code /status} for news, which starts nothing.
 */
@Controller
@RequestMapping("/projects/{id}/progress")
@PreAuthorize("hasRole('USER')")
public class ProjectProgressController {

    private static final Pattern PROJECT_ADDRESS = Pattern.compile("/projects/([0-9a-fA-F-]{36})");

    private static final Set<ProjectWarning.Kind> FACILITY_WARNINGS = Set.of(ProjectWarning.Kind.NO_FACILITY,
            ProjectWarning.Kind.MISSING_COST_INDEX, ProjectWarning.Kind.NOT_OFFERED);

    private final ProjectProgressQueries queries;
    private final ProjectContainers containers;
    private final ProjectEntry entry;
    private final ProjectJobs jobs;
    private final FacilityQueries facilities;

    ProjectProgressController(ProjectProgressQueries queries, ProjectContainers containers, ProjectEntry entry,
            FacilityQueries facilities, ProjectJobs jobs) {
        this.jobs = jobs;
        this.queries = queries;
        this.containers = containers;
        this.entry = entry;
        this.facilities = facilities;
    }

    /** The question which facility is where a container just linked is, with the one in the same system preselected. */
    public record FacilityQuestion(long itemId, String placeName, List<FacilityOverview> facilities, FacilityId preselected) {
    }

    @GetMapping
    String page(Viewer viewer, @PathVariable UUID id, @RequestParam(required = false) Long ask, Model model) {
        entry.refreshProgress(viewer, new ProjectId(id), false);
        fill(viewer, new ProjectId(id), ask, model);
        return "projects/progress";
    }

    @GetMapping("/status")
    String status(Viewer viewer, @PathVariable UUID id, @RequestParam(required = false) Long ask, Model model) {
        fill(viewer, new ProjectId(id), ask, model);
        return "projects/progress-fragments :: poll";
    }

    private void fill(Viewer viewer, ProjectId id, Long ask, Model model) {
        var view = queries.of(viewer, id);
        var choices = containers.available(viewer);
        model.addAttribute("id", id.value());
        model.addAttribute("view", view);
        model.addAttribute("facilityWarnings", facilityWarnings(view));
        model.addAttribute("places", choices.stream().collect(Collectors.groupingBy(
                choice -> Objects.requireNonNullElse(choice.container().placeName(), ""), LinkedHashMap::new,
                Collectors.toList())));
        model.addAttribute("linkedIds", view.containers().stream().map(LinkedContainer::itemId).collect(Collectors.toSet()));
        model.addAttribute("ask", ask);
        model.addAttribute("question", question(viewer, view.containers(), choices, ask));
    }

    /** The built items with no facility bonus, one line for each reason, however many items share it. */
    private static Map<String, String> facilityWarnings(ProgressView view) {
        var names = view.built().stream().collect(Collectors.toMap(row -> row.line().type(), ProgressRow::name));
        return view.warnings().stream()
                .filter(warning -> FACILITY_WARNINGS.contains(warning.kind()) && names.containsKey(warning.type()))
                .collect(Collectors.groupingBy(warning -> warning.kind().name(), LinkedHashMap::new,
                        Collectors.mapping(warning -> names.get(warning.type()), Collectors.joining(", "))));
    }

    private FacilityQuestion question(Viewer viewer, List<LinkedContainer> linked, List<ContainerChoice> choices, Long ask) {
        if (ask == null || linked.stream().noneMatch(container -> container.itemId() == ask)) {
            return null;
        }
        return choices.stream().filter(choice -> choice.container().itemId() == ask && !choice.facilityKnown())
                .findFirst().map(choice -> {
                    var all = facilities.list(viewer).stream().map(FacilityListing::facility).toList();
                    var system = choice.container().solarSystemId();
                    var same = all.stream().filter(facility -> system != null && system.equals(facility.solarSystemId()))
                            .map(FacilityOverview::id).findFirst().orElse(null);
                    return new FacilityQuestion(ask, choice.container().placeName(), all, same);
                }).orElse(null);
    }

    @PostMapping("/refresh")
    String refresh(Viewer viewer, @PathVariable UUID id) {
        entry.refreshProgress(viewer, new ProjectId(id), true);
        return back(id);
    }

    @PostMapping("/containers")
    String link(Viewer viewer, @PathVariable UUID id, @RequestParam long item) {
        containers.link(viewer, new ProjectId(id), item, null);
        return back(id) + "?ask=" + item;
    }

    @PostMapping("/containers/{item}/facility")
    String facility(Viewer viewer, @PathVariable UUID id, @PathVariable long item, @RequestParam UUID facility) {
        containers.link(viewer, new ProjectId(id), item, new FacilityId(facility));
        return back(id);
    }

    @PostMapping("/containers/{item}/unlink")
    String unlink(Viewer viewer, @PathVariable UUID id, @PathVariable long item) {
        containers.unlink(viewer, new ProjectId(id), item);
        return back(id);
    }

    @PostMapping("/jobs/{job}/assign")
    String assign(Viewer viewer, @PathVariable UUID id, @PathVariable long job, @RequestParam UUID project,
            RedirectAttributes flash) {
        jobs.assign(viewer, job, new ProjectId(project));
        flash.addFlashAttribute("decided", job);
        flash.addFlashAttribute("decision", project.equals(id) ? "here" : "elsewhere");
        return back(id);
    }

    @PostMapping("/jobs/{job}/reject")
    String reject(Viewer viewer, @PathVariable UUID id, @PathVariable long job, RedirectAttributes flash) {
        jobs.reject(viewer, job);
        flash.addFlashAttribute("decided", job);
        flash.addFlashAttribute("decision", "rejected");
        return back(id);
    }

    @PostMapping("/jobs/{job}/undo")
    String undo(Viewer viewer, @PathVariable UUID id, @PathVariable long job) {
        jobs.undo(viewer, job);
        return back(id);
    }

    private static String back(UUID id) {
        return "redirect:/projects/" + id + "/progress";
    }

    @ExceptionHandler({ProjectNotFoundException.class, JobNotFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    String notFound() {
        return "projects/not-found";
    }

    @ExceptionHandler({ContainerTakenException.class, ContainerNotFoundException.class, FacilityNotFoundException.class})
    String refused(RuntimeException problem, HttpServletRequest request, RedirectAttributes flash) {
        var found = PROJECT_ADDRESS.matcher(request.getRequestURI());
        if (!found.find()) {
            throw new IllegalStateException("A refused change was not on a project's address: " + request.getRequestURI(), problem);
        }
        flash.addFlashAttribute("error", switch (problem) {
            case ContainerTakenException taken -> "taken";
            case ContainerNotFoundException missing -> "gone";
            default -> "facility";
        });
        return back(UUID.fromString(found.group(1)));
    }
}
