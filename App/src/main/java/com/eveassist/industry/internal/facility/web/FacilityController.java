package com.eveassist.industry.internal.facility.web;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.facility.application.FacilityEditing;
import com.eveassist.industry.internal.facility.application.FacilityListing;
import com.eveassist.industry.internal.facility.application.FacilityNotFoundException;
import com.eveassist.industry.internal.facility.application.FacilityPage;
import com.eveassist.industry.internal.facility.application.FacilityQueries;
import com.eveassist.industry.internal.facility.application.InvalidFacilityNameException;
import com.eveassist.industry.internal.facility.domain.FacilityStructure;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.SecurityBand;
import com.eveassist.sde.SolarSystem;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The account's facilities: the list at {@code /facilities}, and each facility's own page with the whole form at
 * {@code /facilities/{id}} (a new one at {@code /facilities/new}), as the developer decided on 2026-12-03 (layout A). The
 * page draws its parts again as the form changes ({@code /facilities/redraw}), before anything is saved. The Default
 * facility dropdown of a project leads here with {@code project}, and that of the project defaults with
 * {@code from=defaults}; a facility added then returns the user there. A facility belongs to the account and not to a project.
 */
@Controller
@RequestMapping("/facilities")
@PreAuthorize("hasRole('USER')")
class FacilityController {

    /** The parts of the page that {@code /facilities/redraw} can draw again. */
    private static final Set<String> PARTS = Set.of("place", "fitting", "summary");

    private final FacilityQueries queries;
    private final FacilityEditing editing;
    private final FacilityPage page;

    FacilityController(FacilityQueries queries, FacilityEditing editing, FacilityPage page) {
        this.queries = queries;
        this.editing = editing;
        this.page = page;
    }

    /**
     * A facility as the list shows it.
     *
     * @param structure the SDE's name of its structure, or null for one the SDE does not know
     * @param otherStructure the form's key of a structure the SDE does not know, for the page to name it, or null
     * @param indicesTypedAt when its oldest index was typed, or null when it has none
     */
    record Row(FacilityListing listing, String structure, String otherStructure, SolarSystem system, Instant indicesTypedAt) {
    }

    /** {@code project} is the project the user came from (the Default facility dropdown), to offer a way back and to return to after adding one. */
    @GetMapping
    String list(Viewer viewer, @RequestParam(required = false) String project, @RequestParam(required = false) String from, Model model) {
        cameFrom(model, project, from);
        model.addAttribute("facilities", queries.list(viewer).stream().map(listing -> {
            var facility = listing.facility();
            var known = page.structure(viewer, facility.structure()).map(structure -> structure.name()).orElse(null);
            var other = known != null || !(facility.structure() instanceof FacilityStructure.NpcStation
                    || facility.structure() instanceof FacilityStructure.OtherUpwell) ? null : FacilityForm.key(facility.structure());
            return new Row(listing, known, other,
                    facility.solarSystemId() == null ? null : page.solarSystem(viewer, facility.solarSystemId()).orElse(null),
                    facility.indicesEnteredAt().values().stream().min(Comparator.naturalOrder()).orElse(null));
        }).toList());
        return "facilities/list";
    }

    @GetMapping("/new")
    String create(Viewer viewer, @RequestParam(required = false) String project, @RequestParam(required = false) String from, Model model) {
        cameFrom(model, project, from);
        editor(viewer, model, null, FacilityForm.empty(), Map.of());
        return "facilities/editor";
    }

    @GetMapping("/{id}")
    String edit(Viewer viewer, @PathVariable UUID id, @RequestParam(required = false) String project, @RequestParam(required = false) String from,
            Model model) {
        var facility = queries.find(viewer, new FacilityId(id));
        cameFrom(model, project, from);
        editor(viewer, model, id, FacilityForm.of(facility), facility.indicesEnteredAt());
        return "facilities/editor";
    }

    /**
     * A facility added for a project returns to that project's Settings, where it can be chosen, and one added from the
     * project defaults to them. Added from the menu, the list. A refused one comes back with what was typed.
     */
    @PostMapping
    String add(Viewer viewer, @RequestParam MultiValueMap<String, String> sent, @RequestParam(required = false) String project,
            @RequestParam(required = false) String from, Model model, HttpServletResponse response) {
        var form = FacilityForm.of(sent);
        try {
            editing.add(viewer, form.values());
        } catch (InvalidFacilityNameException | IllegalArgumentException refused) {
            return refused(viewer, model, response, null, form, project, from, refused);
        }
        if (fromDefaults(from)) {
            return "redirect:/project-defaults";
        }
        var id = projectId(project);
        return id == null ? "redirect:/facilities" : "redirect:/projects/" + id + "#settings";
    }

    @PostMapping("/{id}")
    String change(Viewer viewer, @PathVariable UUID id, @RequestParam MultiValueMap<String, String> sent,
            @RequestParam(required = false) String project, @RequestParam(required = false) String from, Model model,
            HttpServletResponse response) {
        var form = FacilityForm.of(sent);
        try {
            editing.change(viewer, new FacilityId(id), form.values());
        } catch (InvalidFacilityNameException | IllegalArgumentException refused) {
            return refused(viewer, model, response, id, form, project, from, refused);
        }
        return listing(project, from);
    }

    @PostMapping("/{id}/delete")
    String delete(Viewer viewer, @PathVariable UUID id, @RequestParam(required = false) String project,
            @RequestParam(required = false) String from, RedirectAttributes flash) {
        var deleted = editing.delete(viewer, new FacilityId(id));
        flash.addFlashAttribute("deletedDrafts", deleted.draftProjectsChanged());
        return listing(project, from);
    }

    /**
     * The parts of the facility page that depend on what the form holds, drawn again from it without saving: {@code place}
     * (the system or band and the indices: a system just chosen brings the indices typed for it), {@code fitting} (the
     * structure's bonuses, services and rigs) and {@code summary}. They are swapped out of band, so a box being typed in is
     * never replaced.
     */
    @PostMapping("/redraw")
    String redraw(Viewer viewer, @RequestParam MultiValueMap<String, String> sent, @RequestParam(defaultValue = "summary") String parts,
            @RequestParam(required = false) UUID facility, Model model) {
        var form = FacilityForm.of(sent);
        var drawn = Arrays.stream(parts.split(",")).map(String::strip).filter(PARTS::contains).toList();
        if (drawn.contains("place")) {
            Integer system = null;
            try {
                system = form.system();
            } catch (NumberFormatException notASystem) {
                // drawn with no system
            }
            var place = system == null ? null : page.place(viewer, system, facility == null ? null : new FacilityId(facility)).orElse(null);
            form = form.inSystem(place == null ? null : system, place == null ? Map.of() : place.indices());
        }
        editor(viewer, model, facility, form, Map.of());
        model.addAttribute("parts", drawn);
        return "facilities/editor :: redraw";
    }

    /** The solar systems whose name has what is typed, to choose one from. */
    @GetMapping("/systems")
    String systems(Viewer viewer, @RequestParam(name = "systemSearch", defaultValue = "") String text, Model model) {
        model.addAttribute("systems", page.systems(viewer, text));
        model.addAttribute("searched", !text.isBlank());
        return "facilities/editor :: systemResults";
    }

    private String refused(Viewer viewer, Model model, HttpServletResponse response, UUID id, FacilityForm form, String project, String from,
            RuntimeException refused) {
        response.setStatus(HttpStatus.UNPROCESSABLE_CONTENT.value());
        cameFrom(model, project, from);
        model.addAttribute("facilityError", refused instanceof InvalidFacilityNameException ? "name" : "invalid");
        editor(viewer, model, id, form, Map.of());
        return "facilities/editor";
    }

    /**
     * What the facility page draws. A form whose structure or system is not one yet is drawn as if it had none, and a
     * summary that cannot be worked out says so.
     */
    private void editor(Viewer viewer, Model model, UUID id, FacilityForm form, Map<IndustryActivity, Instant> indicesTypedAt) {
        FacilityStructure structure;
        try {
            structure = form.structureValue();
        } catch (IllegalArgumentException notAStructure) {
            structure = null;
        }
        FacilityPage.SystemPlace place = null;
        SecurityBand band = null;
        try {
            var system = form.system();
            place = system == null ? null : page.place(viewer, system, id == null ? null : new FacilityId(id)).orElse(null);
            band = place != null ? place.system().band() : form.band();
        } catch (IllegalArgumentException notAPlace) {
            // drawn with no system and no band
        }
        model.addAttribute("id", id);
        model.addAttribute("form", form);
        model.addAttribute("structures", page.structures(viewer));
        model.addAttribute("fitting", page.fitting(viewer, structure, band));
        model.addAttribute("place", place);
        model.addAttribute("band", band);
        model.addAttribute("activities", List.of(IndustryActivity.values()));
        model.addAttribute("taxCategories", List.of(TaxCategory.values()));
        model.addAttribute("bands", List.of(SecurityBand.values()));
        model.addAttribute("indicesTypedAt", indicesTypedAt);
        try {
            model.addAttribute("summary", page.summary(viewer, form.forSummary().values()));
        } catch (InvalidFacilityNameException | IllegalArgumentException cannotBeWorkedOut) {
            model.addAttribute("summary", null);
        }
    }

    private static void cameFrom(Model model, String project, String from) {
        model.addAttribute("project", projectId(project));
        model.addAttribute("fromDefaults", fromDefaults(from));
        var list = listing(project, from).substring("redirect:".length());
        model.addAttribute("listUrl", list);
        // the query that keeps where the user came from on a link to another facilities page
        model.addAttribute("cameFrom", list.substring("/facilities".length()));
    }

    /** The project id the user came from, or null for nothing or for anything that is not one, so the address cannot be pointed anywhere else. */
    private static UUID projectId(String project) {
        try {
            return project == null || project.isBlank() ? null : UUID.fromString(project.strip());
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /** Only this one word is taken, so the address cannot be pointed anywhere else. */
    private static boolean fromDefaults(String from) {
        return "defaults".equals(from);
    }

    /** The list again, still remembering where the user came from. */
    private static String listing(String project, String from) {
        if (fromDefaults(from)) {
            return "redirect:/facilities?from=defaults";
        }
        var id = projectId(project);
        return id == null ? "redirect:/facilities" : "redirect:/facilities?project=" + id;
    }

    @ExceptionHandler(FacilityNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    String notFound() {
        return "facilities/not-found";
    }
}
