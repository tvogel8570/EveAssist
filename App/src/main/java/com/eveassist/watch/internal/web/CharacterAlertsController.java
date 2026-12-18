package com.eveassist.watch.internal.web;

import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.esi.EsiClient;
import com.eveassist.identity.Viewer;
import com.eveassist.watch.internal.AlertType;
import com.eveassist.watch.internal.DestinationService;
import com.eveassist.watch.internal.Layout;
import com.eveassist.watch.internal.Ping;
import com.eveassist.watch.internal.RuleRepository;
import com.eveassist.watch.internal.RuleService;
import com.eveassist.watch.internal.TestMessageService;
import com.eveassist.watch.internal.WatchConsentService;
import com.eveassist.watch.internal.background.MessagePreview;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/** The attack alerts page of one of the viewer's characters: the switch, its setup steps and its rules. */
@Controller
@RequestMapping("/characters/{id}/alerts")
@PreAuthorize("hasRole('USER')")
class CharacterAlertsController {

    /** The rule form's values, as typed. */
    record Form(Set<AlertType> types, Ping ping, UUID destination, String channel, String intro, Layout layout) {

        static Form fresh(UUID destination) {
            return new Form(EnumSet.of(AlertType.POCO_ATTACKED, AlertType.POCO_REINFORCED), Ping.EVERYONE, destination,
                    "", "", Layout.FULL);
        }

        static Form of(RuleRepository.Settings settings) {
            return new Form(settings.types(), settings.ping(), settings.destination(), settings.channel(),
                    settings.intro() == null ? "" : settings.intro(), settings.layout());
        }

        RuleRepository.Settings settings() {
            return new RuleRepository.Settings(types, ping, destination, channel, intro, layout);
        }
    }

    /** The alert types as the form groups them. */
    record Group(String key, List<AlertType> types) {
    }

    private static final List<Group> GROUPS = List.of(
            new Group("poco", List.of(AlertType.POCO_ATTACKED, AlertType.POCO_REINFORCED)),
            new Group("structure", List.of(AlertType.STRUCTURE_UNDER_ATTACK, AlertType.STRUCTURE_LOST_SHIELDS,
                    AlertType.STRUCTURE_LOST_ARMOR, AlertType.STRUCTURE_DESTROYED)),
            new Group("structurePower", List.of(AlertType.STRUCTURE_FUEL, AlertType.STRUCTURE_SERVICES_OFFLINE,
                    AlertType.STRUCTURE_LOW_POWER, AlertType.STRUCTURE_HIGH_POWER)),
            new Group("starbase", List.of(AlertType.STARBASE_ATTACKED, AlertType.STARBASE_FUEL)));

    private static final DateTimeFormatter READ_AT =
            DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm").withZone(ZoneOffset.UTC);

    private final LinkedCharacters characters;
    private final WatchConsentService consent;
    private final RuleService rules;
    private final DestinationService destinations;
    private final TestMessageService tests;
    private final MessagePreview preview;

    CharacterAlertsController(LinkedCharacters characters, WatchConsentService consent, RuleService rules,
            DestinationService destinations, TestMessageService tests, MessagePreview preview) {
        this.characters = characters;
        this.consent = consent;
        this.rules = rules;
        this.destinations = destinations;
        this.tests = tests;
        this.preview = preview;
    }

    @GetMapping
    String page(Viewer viewer, @PathVariable UUID id, @RequestParam(name = "new", required = false) String adding,
            @RequestParam(required = false) UUID edit,
            @RequestParam(required = false) String linked, @RequestParam(required = false) String saved,
            @RequestParam(required = false) String destination,
            Model model) {
        var character = own(viewer, id);
        model.addAttribute("linked", linked != null);
        model.addAttribute("saved", saved != null);
        model.addAttribute("destinationSaved", destination != null);
        Form form = null;
        UUID editing = null;
        if (edit != null) {
            var rule = rules.rules(viewer, id).stream().filter(r -> r.id().equals(edit)).findFirst();
            editing = rule.map(RuleRepository.Rule::id).orElse(null);
            form = rule.map(r -> Form.of(r.settings())).orElse(null);
        }
        return show(viewer, character, model, form, editing, adding != null);
    }

    @PostMapping("/on")
    String on(Viewer viewer, @PathVariable UUID id) {
        own(viewer, id);
        consent.turnOn(viewer, id);
        return back(id);
    }

    @PostMapping("/off")
    String off(Viewer viewer, @PathVariable UUID id) {
        own(viewer, id);
        consent.turnOff(viewer, id);
        return back(id);
    }

    @PostMapping("/rules")
    String create(Viewer viewer, @PathVariable UUID id, @RequestParam(required = false) Set<AlertType> types,
            @RequestParam Ping ping, @RequestParam(required = false) UUID destination,
            @RequestParam(defaultValue = "") String channel, @RequestParam(defaultValue = "") String intro,
            @RequestParam Layout layout, Model model) {
        var character = own(viewer, id);
        var form = new Form(types == null ? Set.of() : types, ping, destination, channel, intro, layout);
        var result = rules.create(viewer, id, form.settings());
        if (result == RuleService.Result.DONE) {
            return back(id) + "?saved";
        }
        model.addAttribute("problem", result.name());
        return show(viewer, character, model, form, null, true);
    }

    @PostMapping("/rules/{rule}")
    String update(Viewer viewer, @PathVariable UUID id, @PathVariable UUID rule,
            @RequestParam(required = false) Set<AlertType> types, @RequestParam Ping ping,
            @RequestParam(required = false) UUID destination, @RequestParam(defaultValue = "") String channel,
            @RequestParam(defaultValue = "") String intro, @RequestParam Layout layout, Model model) {
        var character = own(viewer, id);
        var form = new Form(types == null ? Set.of() : types, ping, destination, channel, intro, layout);
        var result = rules.update(viewer, rule, form.settings());
        if (result == RuleService.Result.DONE) {
            return back(id) + "?saved";
        }
        model.addAttribute("problem", result.name());
        return show(viewer, character, model, form, rule, false);
    }

    /** Sends a test with what the form holds, saved or not, and shows the form again as it was. */
    @PostMapping("/test")
    String test(Viewer viewer, @PathVariable UUID id, @RequestParam(required = false) UUID editing,
            @RequestParam(required = false) Set<AlertType> types, @RequestParam Ping ping,
            @RequestParam(required = false) UUID destination, @RequestParam(defaultValue = "") String channel,
            @RequestParam(defaultValue = "") String intro, @RequestParam Layout layout, Model model) {
        var character = own(viewer, id);
        var form = new Form(types == null ? Set.of() : types, ping, destination, channel, intro, layout);
        tested(model, tests.send(viewer, destination, channel, character.name()));
        return show(viewer, character, model, form, editing, editing == null);
    }

    @PostMapping("/rules/{rule}/test")
    String testSaved(Viewer viewer, @PathVariable UUID id, @PathVariable UUID rule, Model model) {
        var character = own(viewer, id);
        rules.rules(viewer, id).stream().filter(r -> r.id().equals(rule)).findFirst().ifPresent(found -> tested(model,
                tests.send(viewer, found.settings().destination(), found.settings().channel(), character.name())));
        return show(viewer, character, model, null, null, false);
    }

    @PostMapping("/rules/{rule}/delete")
    String delete(Viewer viewer, @PathVariable UUID id, @PathVariable UUID rule) {
        own(viewer, id);
        rules.delete(viewer, rule);
        return back(id);
    }

    @PostMapping("/rules/{rule}/start")
    String startAgain(Viewer viewer, @PathVariable UUID id, @PathVariable UUID rule) {
        own(viewer, id);
        rules.startAgain(viewer, rule);
        return back(id);
    }

    @PostMapping("/preview")
    String preview(Viewer viewer, @PathVariable UUID id, @RequestParam Layout layout, @RequestParam Ping ping,
            @RequestParam(defaultValue = "") String intro, Model model) {
        var character = own(viewer, id);
        model.addAttribute("preview", preview.html(character.eveCharacterId(), character.name(), layout, ping, intro));
        return "watch/preview :: preview";
    }

    private static void tested(Model model, TestMessageService.Tested tested) {
        model.addAttribute("tested", tested.result().name());
        model.addAttribute("testProblem", tested.problem());
    }

    private String show(Viewer viewer, LinkedCharacter character, Model model, Form form, UUID editing,
            boolean adding) {
        var id = character.id();
        var on = consent.on(viewer, id);
        var permitted = !character.needsReauthorization()
                && character.scopes().contains(EsiClient.NOTIFICATIONS_SCOPE);
        var saved = destinations.list(viewer);
        var own = rules.rules(viewer, id);
        var showForm = on && !saved.isEmpty() && (adding || editing != null || own.isEmpty() && permitted);
        if (showForm && form == null) {
            form = Form.fresh(saved.getFirst().id());
        }
        model.addAttribute("character", character);
        model.addAttribute("on", on);
        model.addAttribute("permitted", permitted);
        model.addAttribute("destinations", saved);
        model.addAttribute("destinationNames", saved.stream().collect(Collectors.toMap(d -> d.id(), d -> d.name())));
        model.addAttribute("rules", own);
        var working = permitted && !own.isEmpty()
                && own.stream().noneMatch(rule -> rule.stopped() || rule.failingSince() != null);
        model.addAttribute("lastRead", on && working ? consent.lastRead(viewer, id).map(READ_AT::format).orElse(null)
                : null);
        model.addAttribute("form", showForm ? form : null);
        model.addAttribute("editing", showForm ? editing : null);
        model.addAttribute("groups", GROUPS);
        model.addAttribute("pings", Ping.values());
        model.addAttribute("layouts", Layout.values());
        if (showForm) {
            model.addAttribute("preview", preview.html(character.eveCharacterId(), character.name(), form.layout(),
                    form.ping(), form.intro()));
        }
        return "watch/character";
    }

    private LinkedCharacter own(Viewer viewer, UUID id) {
        return characters.of(viewer).stream().filter(character -> character.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static String back(UUID id) {
        return "redirect:/characters/" + id + "/alerts";
    }
}
