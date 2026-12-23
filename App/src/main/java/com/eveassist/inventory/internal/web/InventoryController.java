package com.eveassist.inventory.internal.web;

import com.eveassist.identity.Viewer;
import com.eveassist.inventory.internal.AssetFetcher;
import com.eveassist.inventory.internal.BrowseFilter;
import com.eveassist.inventory.internal.BrowseFilter.Dimension;
import com.eveassist.inventory.internal.BrowseService;
import com.eveassist.inventory.internal.CorporationFetcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The inventory page. Opening it queues a fetch for each character, which ESI's cache times make free while its copy is
 * current, and shows what is stored at once. The filter is the address: every change asks for {@code /inventory} with
 * htmx, gets only the list back, and pushes the address, so a filtered view can be reloaded, bookmarked and sent. The
 * status block asks for news every two seconds while a fetch runs, and the list asks again when the fetch is done.
 */
@Controller
@PreAuthorize("hasRole('USER')")
class InventoryController {

    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);
    /** The column whose list is open, or the minimum, is not sent as hidden fields: its own inputs send it. */
    private static final String MINIMUM = "min";

    private final AssetFetcher fetcher;
    private final CorporationFetcher corporationFetcher;
    private final BrowseService browse;
    private final MessageSource messages;
    private final RememberedFilters remembered;

    InventoryController(AssetFetcher fetcher, CorporationFetcher corporationFetcher, BrowseService browse,
            MessageSource messages, RememberedFilters remembered) {
        this.remembered = remembered;
        this.fetcher = fetcher;
        this.corporationFetcher = corporationFetcher;
        this.browse = browse;
        this.messages = messages;
    }

    /** A corporation's row in the status block: the fetch phase, when, and which Director's token reads it. */
    public record CorporationRow(java.util.UUID id, String name, String phase, String fetchedAt, Integer itemCount,
            String problem, String via) {
    }

    /** A character's row in the status block: the fetch phase and when, in UTC (the account's time zone comes later). */
    public record Row(java.util.UUID id, String name, String phase, String fetchedAt, Integer itemCount,
            String problem, int structures, int structuresNamed) {
    }

    @GetMapping("/inventory")
    String page(Viewer viewer, HttpServletRequest request, HttpServletResponse response, Model model,
            @RequestHeader(value = "HX-Request", required = false) String htmx) {
        // the same address answers the whole page and, to htmx, only the list, so the browser must not mix them up
        response.addHeader("Vary", "HX-Request");
        var partial = htmx != null;
        if (!partial && RememberedFilters.resumes(request)) {
            // the menu link: the page as it was left, at its own address, which the marker is not part of
            return remembered.resumeAt(request, RememberedFilters.Page.INVENTORY, "/inventory");
        }
        var filter = BrowseFilter.parse(request.getParameterMap());
        remembered.remember(request, RememberedFilters.Page.INVENTORY, filter.withLimit(BrowseFilter.FIRST_PAGE).toQuery());
        var open = partial ? openList(request) : null;
        if (!partial) {
            // The page is answered from what is stored. The fetch starts after it is on screen: the status block asks
            // for it when it loads (see status), so a slow or busy fetch never holds up the page.
            fillStatus(viewer, model);
            model.addAttribute("startOnLoad", true);
        }
        fillBrowse(viewer, filter, open, model);
        model.addAttribute("keepOpen", open != null);
        return partial ? "inventory/browse :: partial" : "inventory/list";
    }

    /** The list asked for by the form's open column, or null when none is open or the form says it is closed. */
    private static String openList(HttpServletRequest request) {
        var values = request.getParameterValues("open");
        if (values == null || values.length == 0) {
            return null;
        }
        for (var value : values) {
            if (value.isEmpty()) {
                return null;
            }
        }
        return values[0];
    }

    private void fillBrowse(Viewer viewer, BrowseFilter filter, String open, Model model) {
        model.addAttribute("view", browse.browse(viewer, filter));
        model.addAttribute("filter", filter);
        model.addAttribute("search", filter.search());
        model.addAttribute("sort", filter.sort().name().toLowerCase(java.util.Locale.ROOT));
        model.addAttribute("hidden", hiddenFields(filter, open));
        var locale = LocaleContextHolder.getLocale();
        var columns = new ArrayList<String[]>();
        browse.columnTitles(viewer).forEach((dimension, title) -> columns.add(new String[] {dimension.parameter, title}));
        columns.add(new String[] {MINIMUM, messages.getMessage("inventory.filter.min", null, locale)});
        model.addAttribute("columns", columns);
    }

    /** The filter as hidden form fields, except for the part a list that is open already holds in its own inputs. */
    private static List<String[]> hiddenFields(BrowseFilter filter, String open) {
        var fields = new ArrayList<String[]>();
        for (var dimension : Dimension.values()) {
            if (dimension.parameter.equals(open)) {
                continue;
            }
            filter.valuesOf(dimension).forEach(value -> fields.add(new String[] {dimension.parameter, value}));
        }
        if (filter.minTotal() > 0 && !MINIMUM.equals(open)) {
            fields.add(new String[] {MINIMUM, String.valueOf(filter.minTotal())});
        }
        return fields;
    }

    /** The values of one column, as a list to tick. Opened from Add filter and from a chip. */
    @GetMapping("/inventory/filter/{column}")
    String filterList(Viewer viewer, @PathVariable String column, HttpServletRequest request, Model model,
            @RequestParam(name = "fq", required = false) String listSearch) {
        var filter = BrowseFilter.parse(request.getParameterMap());
        if (MINIMUM.equals(column)) {
            model.addAttribute("hidden", hiddenFields(filter, MINIMUM));
            model.addAttribute("minimum", filter.minTotal() > 0 ? String.valueOf(filter.minTotal()) : "");
            return "inventory/filter :: minimum";
        }
        var dimension = Dimension.of(column);
        if (dimension == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("facet", browse.facet(viewer, dimension, filter, listSearch));
        model.addAttribute("listSearch", listSearch == null ? "" : listSearch);
        model.addAttribute("hidden", hiddenFields(filter, dimension.parameter));
        // a list may offer one shortcut: a filter that is often wanted, set with one click
        var locale = LocaleContextHolder.getLocale();
        switch (dimension) {
            case HOW -> {
                model.addAttribute("preset", filter.looseOnly().toQuery());
                model.addAttribute("presetLabel", messages.getMessage("inventory.preset.loose", null, locale));
            }
            case PACKAGING -> {
                model.addAttribute("preset", filter.assembledShips().toQuery());
                model.addAttribute("presetLabel", messages.getMessage("inventory.preset.assembledShips", null, locale));
            }
            default -> model.addAttribute("preset", "");
        }
        model.addAttribute("clear", filter.without(dimension).toQuery());
        return "inventory/filter :: facet";
    }

    /** Where one item type is, for the row that was opened. */
    @GetMapping("/inventory/item/{typeId}")
    String where(Viewer viewer, @PathVariable int typeId, HttpServletRequest request, Model model) {
        var filter = BrowseFilter.parse(request.getParameterMap());
        model.addAttribute("lines", browse.where(viewer, filter, typeId));
        model.addAttribute("showCharacters", filter.showCharacters());
        return "inventory/browse :: where";
    }

    /**
     * Where the fetches stand. With {@code start} it also queues them first: the page asks that way once it has loaded,
     * and the fetches are skipped when ESI's copy is still current or one is already running.
     */
    @GetMapping("/inventory/status")
    String status(Viewer viewer, HttpServletRequest request, Model model, HttpServletResponse response,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            @RequestParam(name = "start", required = false) String start,
            @RequestParam(name = "seen", required = false) String seen) {
        if (start != null) {
            fetcher.refresh(viewer);
            corporationFetcher.refresh(viewer);
        }
        fillStatus(viewer, model);
        if (htmx != null && seen != null && !Boolean.TRUE.equals(model.getAttribute("running"))
                && !browse.browse(viewer, BrowseFilter.parse(request.getParameterMap())).fingerprint().equals(seen)) {
            // the last answer of a poll: tell the list, once, that what it shows is no longer what is stored. The page
            // says what it shows with seen, and the poll carries the filter, so the same list can be worked out.
            response.setHeader("HX-Trigger", "browse-refresh");
        }
        return "inventory/fragments :: status";
    }

    @PostMapping("/inventory/refresh")
    String refresh(Viewer viewer) {
        // the button also asks for container names again: renaming one does not change the asset list
        fetcher.refresh(viewer, true);
        corporationFetcher.refresh(viewer, true);
        return "redirect:/inventory";
    }

    /** Every item type the filter lets through, as lines of name, a tab and the total, for Copy as text. */
    @GetMapping(value = "/inventory/export.txt", produces = "text/plain;charset=UTF-8")
    @org.springframework.web.bind.annotation.ResponseBody
    String copyText(Viewer viewer, HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return browse.copyText(viewer, BrowseFilter.parse(request.getParameterMap()));
    }

    /** Everything the filter lets through, one line for each item, character, place and way of holding. */
    @GetMapping("/inventory/export.csv")
    void export(Viewer viewer, HttpServletRequest request, HttpServletResponse response) throws IOException {
        var filter = BrowseFilter.parse(request.getParameterMap());
        var locale = LocaleContextHolder.getLocale();
        response.setContentType("text/csv");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition", "attachment; filename=\"inventory.csv\"");
        response.setHeader("Cache-Control", "no-store");
        var out = response.getWriter();
        var header = new String[] {"inventory.csv.item", "inventory.csv.category", "inventory.csv.group",
                "inventory.csv.character", "inventory.csv.place", "inventory.csv.region", "inventory.csv.how",
                "inventory.csv.quantity", "inventory.csv.blueprint", "inventory.csv.hangar", "inventory.csv.container"};
        out.write(csvLine(java.util.Arrays.stream(header).map(key -> messages.getMessage(key, null, key, locale))
                .toArray(String[]::new)));
        for (var line : browse.export(viewer, filter)) {
            out.write(csvLine(line));
        }
    }

    /**
     * One CSV line. A cell that starts with {@code =}, {@code +}, {@code -} or {@code @} would be run as a formula by a
     * spreadsheet, so it gets a quote in front. Names come from the game, so a hostile name is possible.
     */
    static String csvLine(String... cells) {
        var line = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            var cell = cells[i] == null ? "" : cells[i];
            if (!cell.isEmpty() && "=+-@\t\r".indexOf(cell.charAt(0)) >= 0 && !cell.matches("-?\\d+")) {
                cell = "'" + cell;
            }
            if (i > 0) {
                line.append(',');
            }
            line.append('"').append(cell.replace("\"", "\"\"")).append('"');
        }
        return line.append("\r\n").toString();
    }

    /** The names of the characters in any of the phases, in alphabetical order. */
    private static List<String> namesIn(List<AssetFetcher.CharacterAssets> statuses, AssetFetcher.Phase... phases) {
        var wanted = java.util.EnumSet.copyOf(java.util.Arrays.asList(phases));
        return statuses.stream().filter(status -> wanted.contains(status.phase()))
                .map(AssetFetcher.CharacterAssets::name).sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    private void fillStatus(Viewer viewer, Model model) {
        var statuses = fetcher.status(viewer);
        model.addAttribute("rows", statuses.stream()
                .map(status -> new Row(status.characterId(), status.name(), status.phase().name(),
                        status.fetchedAt() == null ? null : UTC.format(status.fetchedAt()), status.itemCount(),
                        status.problem(), status.structures(), status.structuresNamed()))
                .toList());
        var counts = new java.util.EnumMap<AssetFetcher.Phase, Integer>(AssetFetcher.Phase.class);
        statuses.forEach(status -> counts.merge(status.phase(), 1, Integer::sum));
        model.addAttribute("current", counts.getOrDefault(AssetFetcher.Phase.CURRENT, 0));
        model.addAttribute("waiting", counts.getOrDefault(AssetFetcher.Phase.RUNNING, 0)
                + counts.getOrDefault(AssetFetcher.Phase.NEVER, 0));
        model.addAttribute("failed", counts.getOrDefault(AssetFetcher.Phase.FAILED, 0));
        model.addAttribute("needAttention", counts.getOrDefault(AssetFetcher.Phase.NEEDS_REAUTHORIZATION, 0)
                + counts.getOrDefault(AssetFetcher.Phase.MISSING_SCOPE, 0));
        // who the two failure badges count, for their hover
        model.addAttribute("failedNames", namesIn(statuses, AssetFetcher.Phase.FAILED));
        model.addAttribute("needAttentionNames", namesIn(statuses, AssetFetcher.Phase.NEEDS_REAUTHORIZATION,
                AssetFetcher.Phase.MISSING_SCOPE));
        model.addAttribute("running", fetcher.anyRunning(viewer) || corporationFetcher.anyRunning(viewer));
        // when a Refresh can first find new character assets: the earliest of the characters, not one line each
        var next = fetcher.nextDataAt(viewer);
        model.addAttribute("nextDataAt", next.map(UTC::format).orElse(null));
        model.addAttribute("dataDue", next.isPresent() && !next.get().isAfter(java.time.Instant.now()));
        var corporations = corporationFetcher.status(viewer);
        model.addAttribute("corporationsOn", corporationFetcher.enabled(viewer));
        model.addAttribute("corporationRows", corporations.stream()
                .map(status -> new CorporationRow(status.corporationId(), status.name(), status.phase().name(),
                        status.fetchedAt() == null ? null : UTC.format(status.fetchedAt()), status.itemCount(),
                        status.problem(), status.via()))
                .toList());
    }
}
