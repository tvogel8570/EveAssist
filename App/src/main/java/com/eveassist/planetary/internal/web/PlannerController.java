package com.eveassist.planetary.internal.web;

import com.eveassist.identity.Viewer;
import com.eveassist.planetary.internal.application.PlanRequest;
import com.eveassist.planetary.internal.application.SystemPlanner;
import com.eveassist.planetary.internal.domain.ColonyLimit;
import com.eveassist.planetary.internal.domain.PlanetaryFees;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The system planner. Everything it is asked is in the page's address, so it can be kept or shared, and nothing is
 * saved. The access log drops {@code system} and {@code systemSearch}, which would say where someone lives.
 */
@Controller
@RequestMapping("/planetary/planner")
@PreAuthorize("hasRole('USER')")
class PlannerController {

    private static final int SYSTEMS_SHOWN = 15;
    private static final Map<String, ColonyLimit.Rule> RULES = Map.of("product", ColonyLimit.Rule.PER_PRODUCT,
            "resource", ColonyLimit.Rule.PER_RESOURCE, "none", ColonyLimit.Rule.NONE);

    private final SystemPlanner planner;
    private final SdeService sde;

    PlannerController(SystemPlanner planner, SdeService sde) {
        this.planner = planner;
        this.sde = sde;
    }

    /** What the form's fields hold, as typed. */
    record Typed(String pilots, String planets, String limit, String n, String rate, String sales, String broker,
            String customs, boolean noJumpy, List<Integer> exclude) {

        /** The excluded products with one more, for the link that excludes it. */
        public List<Integer> with(int type) {
            return Stream.concat(exclude.stream(), Stream.of(type)).distinct().toList();
        }

        /** The excluded products but one, for the link that brings it back. */
        public List<Integer> without(int type) {
            return exclude.stream().filter(other -> other != type).toList();
        }
    }

    /** An empty value is none; anything else that is not a type's number is refused. */
    private static List<Integer> excluded(List<String> typed) {
        return typed == null ? List.of()
                : typed.stream().filter(value -> !value.isBlank()).map(Integer::valueOf).distinct().toList();
    }

    /** The systems whose name has what is typed, as links that keep what else was entered. */
    @GetMapping("/systems")
    String systems(@RequestParam(defaultValue = "") String systemSearch, @RequestParam(defaultValue = "1") String pilots,
            @RequestParam(defaultValue = "6") String planets, @RequestParam(defaultValue = "product") String limit,
            @RequestParam(defaultValue = "5") String n, @RequestParam(defaultValue = "10") String rate,
            @RequestParam(defaultValue = "3.375") String sales, @RequestParam(defaultValue = "1.5") String broker,
            @RequestParam(defaultValue = "5") String customs,
            @RequestParam(defaultValue = "") String nojumpy,
            @RequestParam(required = false) List<String> exclude, Model model) {
        List<Integer> without;
        try {
            without = excluded(exclude);
        } catch (NumberFormatException unreadable) {
            without = List.of();
        }
        model.addAttribute("typed", new Typed(pilots, planets, limit, n, rate, sales, broker, customs,
                "1".equals(nojumpy), without));
        if (!systemSearch.isBlank()) {
            model.addAttribute("systems", sde.searchSolarSystems(systemSearch, SYSTEMS_SHOWN));
        }
        return "planetary/planner :: systemResults";
    }

    @GetMapping
    String planner(Viewer viewer, @RequestParam(defaultValue = "") String system,
            @RequestParam(defaultValue = "") String systemSearch, @RequestParam(defaultValue = "1") String pilots,
            @RequestParam(defaultValue = "6") String planets, @RequestParam(defaultValue = "product") String limit,
            @RequestParam(defaultValue = "5") String n, @RequestParam(defaultValue = "10") String rate,
            @RequestParam(defaultValue = "3.375") String sales, @RequestParam(defaultValue = "1.5") String broker,
            @RequestParam(defaultValue = "5") String customs,
            @RequestParam(defaultValue = "") String nojumpy,
            @RequestParam(required = false) List<String> exclude, Model model) {
        List<Integer> without = List.of();
        try {
            without = excluded(exclude);
        } catch (NumberFormatException unreadable) {
            model.addAttribute("badInput", true);
        }
        var typed = new Typed(pilots, planets, limit, n, rate, sales, broker, customs, "1".equals(nojumpy), without);
        model.addAttribute("typed", typed);
        model.addAttribute("system", system);
        model.addAttribute("systemSearch", systemSearch);
        var chosen = system.matches("\\d{1,9}") ? sde.solarSystem(Integer.parseInt(system)) : java.util.Optional.<com.eveassist.sde.SolarSystem>empty();
        chosen.ifPresent(found -> model.addAttribute("systemName", found.name()));
        if (!systemSearch.isBlank()) {
            model.addAttribute("systems", sde.searchSolarSystems(systemSearch, SYSTEMS_SHOWN));
        }
        if (!system.isEmpty() && !model.containsAttribute("badInput")) {
            try {
                var rule = RULES.get(limit);
                var request = new PlanRequest(Integer.parseInt(system), Integer.parseInt(pilots.strip()),
                        Integer.parseInt(planets.strip()), new ColonyLimit(rule, Integer.parseInt(n.strip())),
                        new BigDecimal(rate.strip()), new PlanetaryFees(new BigDecimal(sales.strip()),
                                new BigDecimal(broker.strip()), new BigDecimal(customs.strip())),
                        typed.noJumpy(), typed.exclude().stream().map(TypeId::new).collect(Collectors.toSet()));
                var plan = planner.plan(viewer, request);
                plan.ifPresentOrElse(found -> model.addAttribute("plan", found),
                        () -> model.addAttribute("badInput", true));
            } catch (IllegalArgumentException outOfRange) {
                model.addAttribute("badInput", true);
            }
        }
        return "planetary/planner";
    }
}
