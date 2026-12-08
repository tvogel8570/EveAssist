package com.eveassist.industry.internal.analysis.web;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.AnalysisId;
import com.eveassist.industry.internal.analysis.application.AnalysisAlreadyRunningException;
import com.eveassist.industry.internal.analysis.application.AnalysisChangedException;
import com.eveassist.industry.internal.analysis.application.AnalysisEditing;
import com.eveassist.industry.internal.analysis.application.AnalysisNotFoundException;
import com.eveassist.industry.internal.analysis.application.AnalysisQueries;
import com.eveassist.industry.internal.analysis.application.AnalysisRuns;
import com.eveassist.industry.internal.analysis.application.BranchNode;
import com.eveassist.industry.internal.analysis.application.InvalidAnalysisNameException;
import com.eveassist.industry.internal.analysis.application.MarketDataNotReadyException;
import com.eveassist.industry.internal.analysis.domain.ResultFilters;
import com.eveassist.industry.internal.analysis.domain.SellingBasis;
import com.eveassist.industry.internal.facility.application.FacilityListing;
import com.eveassist.industry.internal.facility.application.FacilityNotFoundException;
import com.eveassist.industry.internal.facility.application.FacilityQueries;
import com.eveassist.industry.internal.project.application.InvalidProjectNameException;
import com.eveassist.industry.internal.project.application.ProjectEntry;
import com.eveassist.industry.internal.project.application.StartProjectFromItemsCommand;
import com.eveassist.industry.internal.shared.application.UnknownProductException;
import com.eveassist.industry.internal.shared.domain.InvalidQuantityException;
import com.eveassist.industry.ProjectItemOffer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

/** The market analysis pages: the list of analyses, and one analysis with its settings and result. */
@Controller
@RequestMapping("/analyses")
@PreAuthorize("hasRole('USER')")
class AnalysisController {

    /** The rows a page of a result shows at first, and how many more each "Show more" adds. */
    static final int ROWS_AT_A_TIME = 200;

    private final AnalysisQueries queries;
    private final AnalysisEditing editing;
    private final AnalysisRuns runs;
    private final FacilityQueries facilities;
    private final org.springframework.context.MessageSource messages;
    private final ProjectEntry projects;

    AnalysisController(AnalysisQueries queries, AnalysisEditing editing, AnalysisRuns runs, FacilityQueries facilities,
            org.springframework.context.MessageSource messages, ProjectEntry projects) {
        this.projects = projects;
        this.queries = queries;
        this.editing = editing;
        this.runs = runs;
        this.facilities = facilities;
        this.messages = messages;
    }

    @GetMapping
    String list(Viewer viewer, Model model) {
        var names = names(queries.marketTree(viewer));
        var analyses = queries.list(viewer);
        var groups = new HashMap<UUID, String>();
        analyses.forEach(listed -> groups.put(listed.analysis().id().value(),
                String.join(", ", listed.analysis().branches().stream()
                        .map(id -> names.getOrDefault(id, "#" + id)).sorted().toList())));
        model.addAttribute("analyses", analyses);
        model.addAttribute("groups", groups);
        return "analyses/list";
    }

    @PostMapping
    String create(Viewer viewer, @RequestParam(defaultValue = "") String name, RedirectAttributes flash) {
        try {
            return toPage(editing.create(viewer, name, Set.of()));
        } catch (InvalidAnalysisNameException e) {
            flash.addFlashAttribute("error", "name");
            return "redirect:/analyses";
        }
    }

    @GetMapping("/{id}")
    String page(Viewer viewer, @PathVariable UUID id, @RequestParam(defaultValue = "" + ROWS_AT_A_TIME) int show, Model model) {
        var analysisId = new AnalysisId(id);
        var overview = queries.get(viewer, analysisId);
        var tree = queries.marketTree(viewer);
        var names = names(tree);
        var chosen = overview.analysis().branches();

        model.addAttribute("overview", overview);
        model.addAttribute("settings", overview.analysis().settings());
        model.addAttribute("tree", tree);
        // a copy the page can ask: it cannot call methods of the JDK's unmodifiable sets
        model.addAttribute("chosen", new HashSet<>(chosen));
        // the branches above a chosen one, so that the tree opens down to what is chosen
        model.addAttribute("opened", above(tree, chosen));
        model.addAttribute("chosenNames", chosen.stream().filter(names::containsKey).map(names::get).sorted().toList());
        // chosen, and no longer offered: the market tree has changed with a new SDE
        model.addAttribute("missing", chosen.stream().filter(branch -> !names.containsKey(branch)).sorted().toList());
        var listed = facilities.list(viewer).stream().map(FacilityListing::facility).toList();
        model.addAttribute("facilities", listed);
        var research = overview.analysis().settings().researchFacility();
        model.addAttribute("researchFacility", research == null ? null
                : listed.stream().filter(facility -> facility.id().equals(research)).findFirst().orElse(null));
        result(viewer, analysisId, show, model);
        if (overview.lastRun() != null) {
            var panel = queries.panel(viewer, analysisId);
            model.addAttribute("panel", panel);
            // the groups above a ticked one, so that the panel's tree opens down to what is ticked
            model.addAttribute("panelOpened", above(panel.groups(), overview.analysis().filters().groups()));
            model.addAttribute("techLevels", List.of(com.eveassist.sde.TechLevel.values()));
            model.addAttribute("noFigureCategory", com.eveassist.industry.internal.analysis.domain.ItemWarning.Category.NO_FIGURE);
        }
        return "analyses/page";
    }

    /** What the result list needs: the part of it that is shown, and what the filters hide. */
    private void result(Viewer viewer, AnalysisId id, int show, Model model) {
        var list = queries.result(viewer, id);
        var shown = Math.max(0, Math.min(show, list.rows().size()));
        model.addAttribute("list", list);
        model.addAttribute("researchGapKinds", com.eveassist.industry.internal.analysis.application.ResultList.RESEARCH_GAPS);
        model.addAttribute("warningCategories", List.of(com.eveassist.industry.internal.analysis.domain.ItemWarning.Category.values()));
        var locale = org.springframework.context.i18n.LocaleContextHolder.getLocale();
        model.addAttribute("rows", list.rows().subList(0, shown).stream()
                .map(row -> ResultRow.of(row, (kind, names) -> messages.getMessage("analysis.warning." + kind, new Object[] {names}, locale)))
                .toList());
        model.addAttribute("more", shown < list.rows().size() ? shown + ROWS_AT_A_TIME : null);
        // the marked items as their rows show them; a HashMap, since the page cannot index the JDK's unmodifiable maps
        var marks = queries.marks(viewer, id);
        var views = new java.util.HashMap<Integer, MarkView>();
        list.rows().forEach(row -> {
            var mark = marks.get(row.typeId());
            if (mark != null) {
                views.put(row.typeId(), new MarkView(mark, row.marginPercent()));
            }
        });
        model.addAttribute("marks", views);
    }

    /**
     * Marks an item of the result, or takes its mark off, and draws its star again with the counts beside "Marked only". The list
     * is not drawn again, so an item unmarked while only marked items are listed stays until the list changes.
     */
    @PostMapping("/{id}/items/{typeId}/mark")
    String mark(Viewer viewer, @PathVariable UUID id, @PathVariable int typeId, @RequestParam boolean marked, Model model) {
        var analysisId = new AnalysisId(id);
        editing.mark(viewer, analysisId, typeId, marked);
        var marks = queries.marks(viewer, analysisId);
        var mark = marks.get(typeId);
        var rows = queries.rows(viewer, analysisId);
        // an item a later run left out can still have its mark taken off; it has no margin now
        var margin = rows.stream().filter(item -> item.typeId() == typeId).findFirst().map(item -> item.marginPercent()).orElse(null);
        var inResult = rows.stream().filter(item -> marks.containsKey(item.typeId())).count();
        // names no request has: a fragment's arguments may not read a request parameter or path variable (Thymeleaf's restricted
        // mode), and this request has id, typeId and marked
        model.addAttribute("markAnalysis", id);
        model.addAttribute("markType", typeId);
        model.addAttribute("markView", mark == null ? null : new MarkView(mark, margin));
        model.addAttribute("markedTotal", inResult);
        return "analyses/page :: markChanged";
    }

    /** A change of a filter: it is stored, and the list alone is drawn again. */
    @PostMapping("/{id}/filters")
    String filter(Viewer viewer, @PathVariable UUID id, @RequestParam int minDaysTraded, @RequestParam BigDecimal minIskPerDay,
            @RequestParam(defaultValue = "false") boolean showUnobtainable,
            @RequestParam(defaultValue = "false") boolean includeNoMargin, @RequestParam(defaultValue = "") String name,
            @RequestParam(name = "group", required = false) List<Integer> groups,
            @RequestParam(name = "tech", required = false) List<com.eveassist.sde.TechLevel> techLevels,
            @RequestParam(defaultValue = "false") boolean onlyInvented, @RequestParam(defaultValue = "false") boolean hideNoFigure,
            @RequestParam(defaultValue = "false") boolean onlyMarked, Model model) {
        var analysisId = new AnalysisId(id);
        var filters = new ResultFilters(minDaysTraded, minIskPerDay, showUnobtainable, includeNoMargin, name,
                groups == null ? Set.of() : Set.copyOf(groups), techLevels == null ? Set.of() : Set.copyOf(techLevels), onlyInvented,
                hideNoFigure, onlyMarked);
        filters.requireEnterable();
        editing.filter(viewer, analysisId, filters);
        model.addAttribute("overview", queries.get(viewer, analysisId));
        result(viewer, analysisId, ROWS_AT_A_TIME, model);
        return "analyses/page :: resultList";
    }

    /** What choosing a selling basis fills into the fee boxes. */
    /**
     * Why one item's figures are what they are, drawn into the row that opens under it in the result (the developer chose
     * this, layout A of documentation/mockups/analysis-breakdown.html, 2026-12-03).
     */
    @GetMapping("/{id}/items/{typeId}")
    String breakdown(Viewer viewer, @PathVariable UUID id, @PathVariable int typeId, Model model) {
        var breakdown = queries.breakdown(viewer, new AnalysisId(id), typeId);
        model.addAttribute("breakdown", breakdown);
        // the market figures and their ladder (layout B of documentation/mockups/analysis-sell-depth.html, 2026-12-04)
        model.addAttribute("check", MarketCheck.of(breakdown));
        model.addAttribute("ladderWidth", MarketCheck.WIDTH);
        return "analyses/fragments :: breakdown";
    }

    @GetMapping("/starting-fees")
    String startingFees(@RequestParam SellingBasis selling, Model model) {
        model.addAttribute("fees", selling.startingFees());
        return "analyses/fragments :: fees(fees=${fees})";
    }

    @PostMapping("/{id}/settings")
    String save(Viewer viewer, @PathVariable UUID id, @ModelAttribute AnalysisForm form, RedirectAttributes flash) {
        var analysisId = new AnalysisId(id);
        var current = queries.get(viewer, analysisId).analysis().settings();
        editing.configure(viewer, analysisId, form.version(), form.applyTo(current), form.branches());
        flash.addFlashAttribute("done", "saved");
        return toPage(analysisId);
    }

    @PostMapping("/{id}/rename")
    String rename(Viewer viewer, @PathVariable UUID id, @RequestParam(defaultValue = "") String name) {
        var analysisId = new AnalysisId(id);
        editing.rename(viewer, analysisId, name);
        return toPage(analysisId);
    }

    @PostMapping("/{id}/run")
    String run(Viewer viewer, @PathVariable UUID id, RedirectAttributes flash) {
        var analysisId = new AnalysisId(id);
        flash.addFlashAttribute("ran", runs.run(viewer, analysisId));
        return toPage(analysisId);
    }

    @PostMapping("/{id}/delete")
    String delete(Viewer viewer, @PathVariable UUID id) {
        editing.delete(viewer, new AnalysisId(id));
        return "redirect:/analyses";
    }

    /**
     * The dialog that starts a project from the marked items: the name, and each item with the quantity the analysis made, which can
     * be changed here (documentation/mockups/analysis-start-project.html, B opening A, the developer, 2026-12-06).
     */
    @GetMapping("/{id}/start-project")
    String startProjectDialog(Viewer viewer, @PathVariable UUID id, Model model) {
        var analysisId = new AnalysisId(id);
        var overview = queries.get(viewer, analysisId);
        var offers = queries.offersFromMarked(viewer, analysisId);
        var names = new HashMap<Integer, String>();
        queries.rows(viewer, analysisId).forEach(row -> names.put(row.typeId(), row.name()));
        model.addAttribute("analysisId", id);
        model.addAttribute("offers", offers.stream().map(offer -> new StartItem(offer.type().value(), names.get(offer.type().value()),
                offer.quantity(), offer.analysisUnitCost(), offer.analysisMarginPercent(), offer.boughtParts().size())).toList());
        model.addAttribute("maxQuantity", ProjectItemOffer.MAX_QUANTITY);
        model.addAttribute("leftOut", queries.marks(viewer, analysisId).size() - offers.size());
        model.addAttribute("projectName", overview.analysis().name() + " – " + java.time.LocalDate.now(java.time.ZoneOffset.UTC));
        return "analyses/start-project :: body";
    }

    /**
     * Starts the project from the items marked now, at the quantities typed, and opens it. An item typed as 0 is left out before the
     * project is made, so it has no say in what the others buy or how their parts are built. An item marked since the dialog opened
     * has no quantity typed and takes the analysis's. The marks stay.
     */
    @PostMapping("/{id}/start-project")
    String startProject(Viewer viewer, @PathVariable UUID id, @RequestParam String name, @RequestParam Map<String, String> form) {
        var analysisId = new AnalysisId(id);
        var marked = queries.offersFromMarked(viewer, analysisId);
        var offers = marked.stream().map(offer -> {
            var typed = form.get("quantity-" + offer.type().value());
            return typed == null ? offer : new ProjectItemOffer(offer.type(), quantity(typed), offer.boughtParts(), offer.builtParts(),
                    offer.analysisUnitCost(), offer.analysisMarginPercent(), offer.terms());
        }).filter(offer -> offer.quantity() != 0).toList();
        if (offers.isEmpty() && !marked.isEmpty()) {
            throw new EveryItemLeftOutException();
        }
        var started = projects.startFromItemsAndCost(viewer, new StartProjectFromItemsCommand(name, offers));
        return "redirect:/projects/" + started.project().value();
    }

    /** Every quantity of the dialog was 0. */
    private static final class EveryItemLeftOutException extends IllegalArgumentException {
    }

    private static long quantity(String typed) {
        try {
            return Long.parseLong(typed.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Not a quantity: " + typed, e);
        }
    }

    @ExceptionHandler(AnalysisNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    String notFound() {
        return "analyses/not-found";
    }

    /** What was asked cannot be done: nothing is written, and the analysis's page says why. */
    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentTypeMismatchException.class, BindException.class,
            FacilityNotFoundException.class, AnalysisChangedException.class, InvalidAnalysisNameException.class,
            MarketDataNotReadyException.class, AnalysisAlreadyRunningException.class, InvalidProjectNameException.class,
            InvalidQuantityException.class, UnknownProductException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class})
    String refused(Exception problem, HttpServletRequest request, HttpServletResponse response) {
        var error = switch (problem) {
            case FacilityNotFoundException e -> "facility";
            case AnalysisChangedException e -> "changed";
            case InvalidAnalysisNameException e -> "name";
            case MarketDataNotReadyException e -> "notReady";
            case AnalysisAlreadyRunningException e -> "running";
            case InvalidProjectNameException e -> "projectName";
            case InvalidQuantityException e -> "quantity";
            case UnknownProductException e -> "unknownItem";
            case EveryItemLeftOutException e -> "noItems";
            default -> "invalid";
        };
        RequestContextUtils.getOutputFlashMap(request).put("error", error);
        // back to the page the form was on: /analyses/{id}/... gives /analyses/{id}
        var parts = request.getRequestURI().substring(request.getContextPath().length()).split("/");
        var back = parts.length > 3 ? "/analyses/" + parts[2] : "/analyses";
        RequestContextUtils.saveOutputFlashMap(back, request, response);
        return "redirect:" + back;
    }

    private static String toPage(AnalysisId id) {
        return "redirect:/analyses/" + id.value();
    }

    /** What each branch is called where it is listed alone: with its parent in front ("Recon Ships-Gallente"), since "Gallente" alone is in many groups. */
    private static Map<Integer, String> names(List<BranchNode> tree) {
        var names = new HashMap<Integer, String>();
        collect(tree, null, names);
        return names;
    }

    private static void collect(List<BranchNode> nodes, String parent, Map<Integer, String> names) {
        nodes.forEach(node -> {
            names.put(node.id(), parent == null ? node.name() : parent + "-" + node.name());
            collect(node.children(), node.name(), names);
        });
    }

    private static Set<Integer> above(List<BranchNode> tree, Set<Integer> chosen) {
        var result = new HashSet<Integer>();
        tree.forEach(node -> holdsChosen(node, chosen, result));
        return result;
    }

    private static boolean holdsChosen(BranchNode node, Set<Integer> chosen, Set<Integer> result) {
        var below = false;
        for (var child : node.children()) {
            below |= holdsChosen(child, chosen, result);
        }
        if (below) {
            result.add(node.id());
        }
        return below || chosen.contains(node.id());
    }
}
