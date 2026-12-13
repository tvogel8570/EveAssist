package com.eveassist.watch.internal.web;

import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.Viewer;
import com.eveassist.watch.internal.DestinationRepository;
import com.eveassist.watch.internal.DestinationService;
import com.eveassist.watch.internal.RuleRepository;
import com.eveassist.watch.internal.RuleService;
import com.eveassist.watch.internal.TestMessageService;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** The account's alert destinations. A token is typed here and never shown. */
@Controller
@RequestMapping("/alerts/destinations")
@PreAuthorize("hasRole('USER')")
class DestinationsController {

    /** A destination with what the page says about the rules that send to it. */
    record Row(DestinationRepository.Destination destination, List<String> usedBy, String problem) {
    }

    private final DestinationService destinations;
    private final RuleService rules;
    private final LinkedCharacters characters;
    private final TestMessageService tests;

    DestinationsController(DestinationService destinations, RuleService rules, LinkedCharacters characters,
            TestMessageService tests) {
        this.destinations = destinations;
        this.rules = rules;
        this.characters = characters;
        this.tests = tests;
    }

    @GetMapping
    String page(Viewer viewer, @RequestParam(required = false) String add, @RequestParam(required = false) UUID from,
            @RequestParam(required = false) String done, Model model) {
        model.addAttribute("done", done != null);
        return show(viewer, model, from, add != null);
    }

    /** Saves the destination and, when a channel is given, sends a test to it. */
    @PostMapping
    String create(Viewer viewer, @RequestParam(defaultValue = "") String name,
            @RequestParam(defaultValue = "") String token, @RequestParam(defaultValue = "") String channel,
            @RequestParam(required = false) UUID from, Model model) {
        var created = destinations.createSlack(viewer, name, token);
        if (created.result() != DestinationService.Result.DONE) {
            model.addAttribute("problem", created.result().name());
            model.addAttribute("name", name);
            model.addAttribute("channel", channel);
            return show(viewer, model, from, true);
        }
        if (!channel.isBlank()) {
            var tested = tests.send(viewer, created.id(), channel, "your characters");
            model.addAttribute("tested", tested.result().name());
            model.addAttribute("testProblem", tested.problem());
            model.addAttribute("done", true);
            return show(viewer, model, from, false);
        }
        return own(viewer, from) != null ? "redirect:/characters/" + from + "/alerts?destination"
                : "redirect:/alerts/destinations?done";
    }

    @PostMapping("/{id}/token")
    String replaceToken(Viewer viewer, @PathVariable UUID id, @RequestParam(defaultValue = "") String token,
            Model model) {
        var result = destinations.replaceToken(viewer, id, token);
        if (result == DestinationService.Result.DONE) {
            return "redirect:/alerts/destinations?done";
        }
        model.addAttribute("problem", result.name());
        return show(viewer, model, null, false);
    }

    @PostMapping("/{id}/delete")
    String delete(Viewer viewer, @PathVariable UUID id, Model model) {
        var result = destinations.delete(viewer, id);
        if (result == DestinationService.Result.DONE) {
            return "redirect:/alerts/destinations";
        }
        model.addAttribute("problem", result.name());
        return show(viewer, model, null, false);
    }

    private String show(Viewer viewer, Model model, UUID from, boolean adding) {
        var own = characters.of(viewer);
        var all = own.stream().flatMap(character -> rules.rules(viewer, character.id()).stream()).toList();
        Map<UUID, String> names = own.stream().collect(Collectors.toMap(LinkedCharacter::id, LinkedCharacter::name));
        var rows = destinations.list(viewer).stream().map(destination -> {
            var using = all.stream().filter(rule -> rule.settings().destination().equals(destination.id())).toList();
            var usedBy = using.stream().map(rule -> names.get(rule.characterId()))
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            var problem = using.stream().filter(rule -> rule.stopped() || rule.failingSince() != null)
                    .map(RuleRepository.Rule::lastError).findFirst().orElse(null);
            return new Row(destination, List.copyOf(usedBy), problem);
        }).toList();
        model.addAttribute("rows", rows);
        model.addAttribute("adding", adding || rows.isEmpty());
        model.addAttribute("from", own(viewer, from));
        return "watch/destinations";
    }

    /** The character the user came from, if it is theirs. */
    private LinkedCharacter own(Viewer viewer, UUID id) {
        return id == null ? null : characters.of(viewer).stream().filter(character -> character.id().equals(id))
                .findFirst().orElse(null);
    }
}
