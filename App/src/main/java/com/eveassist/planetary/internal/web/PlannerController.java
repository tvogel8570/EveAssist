package com.eveassist.planetary.internal.web;

import com.eveassist.identity.Viewer;
import com.eveassist.planetary.internal.application.PlanRequest;
import com.eveassist.planetary.internal.application.SystemPlanner;
import com.eveassist.planetary.internal.domain.ColonyLimit;
import com.eveassist.planetary.internal.domain.PlanetaryFees;
import com.eveassist.sde.SdeService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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
            String customs, List<String> make, boolean noJumpy) {
    }

    /** The systems whose name has what is typed, as links that keep what else was entered. */
    @GetMapping("/systems")
    String systems(@RequestParam(defaultValue = "") String systemSearch, @RequestParam(defaultValue = "1") String pilots,
            @RequestParam(defaultValue = "6") String planets, @RequestParam(defaultValue = "product") String limit,
            @RequestParam(defaultValue = "5") String n, @RequestParam(defaultValue = "12.5") String rate,
            @RequestParam(defaultValue = "3.375") String sales, @RequestParam(defaultValue = "1.5") String broker,
            @RequestParam(defaultValue = "5") String customs, @RequestParam(required = false) List<String> make,
            @RequestParam(defaultValue = "") String nojumpy, Model model) {
        model.addAttribute("typed", new Typed(pilots, planets, limit, n, rate, sales, broker, customs, made(make),
                "1".equals(nojumpy)));
        if (!systemSearch.isBlank()) {
            model.addAttribute("systems", sde.searchSolarSystems(systemSearch, SYSTEMS_SHOWN));
        }
        return "planetary/planner :: systemResults";
    }

    /** P2 alone when no tier is ticked: an unticked box sends nothing. */
    private static List<String> made(List<String> make) {
        return make == null || make.isEmpty() ? List.of("p2") : make;
    }

    @GetMapping
    String planner(Viewer viewer, @RequestParam(defaultValue = "") String system,
            @RequestParam(defaultValue = "") String systemSearch, @RequestParam(defaultValue = "1") String pilots,
            @RequestParam(defaultValue = "6") String planets, @RequestParam(defaultValue = "product") String limit,
            @RequestParam(defaultValue = "5") String n, @RequestParam(defaultValue = "12.5") String rate,
            @RequestParam(defaultValue = "3.375") String sales, @RequestParam(defaultValue = "1.5") String broker,
            @RequestParam(defaultValue = "5") String customs, @RequestParam(required = false) List<String> make,
            @RequestParam(defaultValue = "") String nojumpy, Model model) {
        var typed = new Typed(pilots, planets, limit, n, rate, sales, broker, customs, made(make), "1".equals(nojumpy));
        model.addAttribute("typed", typed);
        model.addAttribute("system", system);
        model.addAttribute("systemSearch", systemSearch);
        var chosen = system.matches("\\d{1,9}") ? sde.solarSystem(Integer.parseInt(system)) : java.util.Optional.<com.eveassist.sde.SolarSystem>empty();
        chosen.ifPresent(found -> model.addAttribute("systemName", found.name()));
        if (!systemSearch.isBlank()) {
            model.addAttribute("systems", sde.searchSolarSystems(systemSearch, SYSTEMS_SHOWN));
        }
        if (!system.isEmpty()) {
            try {
                var rule = RULES.get(limit);
                var request = new PlanRequest(Integer.parseInt(system), Integer.parseInt(pilots.strip()),
                        Integer.parseInt(planets.strip()), new ColonyLimit(rule, Integer.parseInt(n.strip())),
                        new BigDecimal(rate.strip()), new PlanetaryFees(new BigDecimal(sales.strip()),
                                new BigDecimal(broker.strip()), new BigDecimal(customs.strip())),
                        typed.make().stream().map(PlannerController::tier).collect(Collectors.toSet()), typed.noJumpy());
                var plan = planner.plan(viewer, request);
                plan.ifPresentOrElse(found -> model.addAttribute("plan", found),
                        () -> model.addAttribute("badInput", true));
            } catch (IllegalArgumentException outOfRange) {
                model.addAttribute("badInput", true);
            }
        }
        return "planetary/planner";
    }

    private static int tier(String make) {
        return switch (make) {
            case "p2" -> 2;
            case "p3" -> 3;
            default -> throw new IllegalArgumentException("Not a tier the planner makes");
        };
    }
}
