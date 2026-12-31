package com.eveassist.planetary.internal.application;

import com.eveassist.characters.Feature;
import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.esi.EsiClient;
import com.eveassist.identity.Viewer;
import com.eveassist.planetary.internal.domain.Extraction;
import com.eveassist.planetary.internal.domain.Shortfall;
import com.eveassist.planetary.internal.persistence.ColonyRepository;
import com.eveassist.sde.PlanetarySchematic;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/** What a viewer's colonies are doing, as ESI last showed them. */
@Service
public class ColonyOverview {

    /** ESI's own cache time for colonies. */
    private static final Duration CACHE_TIME = Duration.ofMinutes(10);
    private static final Duration SOON = Duration.ofDays(1);
    /** From one restart of the extractors to the next. */
    private static final Duration RUN = Duration.ofDays(5);

    /** A length of time in whole days and hours. */
    public record Span(long days, long hours) {

        static Span between(Instant from, Instant to) {
            var length = Duration.between(from, to).abs();
            return new Span(length.toDays(), length.toHoursPart());
        }
    }

    /**
     * An extractor. {@code product} is null for one that has no program. {@code remaining} is the time until it expires,
     * or since it did.
     */
    public record Extractor(String product, Instant expires, Span remaining, boolean expired, boolean soon,
            long perHour) {
    }

    /** The factories of a colony that run one recipe. */
    public record Factories(String product, long count) {
    }

    /** How long one program supplies the factories that use it, and how long the program runs. */
    public record Fed(double days, double programDays) {

        public boolean runsDry() {
            return days < programDays;
        }
    }

    /** A raw resource that runs out before the restart: the units missing, and those held, processed or not. */
    public record Shortage(String resource, long units, long stored) {
    }

    /**
     * One colony. {@code lastCycled} is when a factory of it last began a cycle, for a colony with no extractor, and
     * {@code fed} is null where no factory uses what is extracted.
     */
    public record Colony(UUID characterId, String character, String system, String planet, String planetType, List<Extractor> extractors,
            List<Factories> factories, long factoryCount, LocalDate lastCycled, Fed fed, Instant changed,
            Span changedAgo, List<Shortage> shortages) {

        private Instant firstExpiry() {
            return extractors.stream().map(Extractor::expires).filter(Objects::nonNull)
                    .min(Comparator.naturalOrder()).orElse(Instant.MAX);
        }
    }

    /**
     * A character with colonies, the soonest to expire first. {@code soonest} is null where none of them extracts, and
     * {@code changed} is the latest change to any of them.
     */
    public record Pilot(UUID characterId, String character, Extractor soonest, Instant changed, Span changedAgo,
            List<Colony> colonies) {
    }

    /**
     * When a character was last read. {@code minutesAgo} is null while its last read has a problem, and
     * {@code mayRefresh} is false inside ESI's cache time.
     */
    public record Reading(UUID characterId, String character, Long minutesAgo, boolean mayRefresh, Instant readAt) {
    }

    /**
     * @param withoutPermission characters that have not granted the planets permission, or need authorizing again
     * @param waiting           characters not read yet
     * @param failed            characters whose last read did not get everything
     */
    public record Page(boolean on, List<Colony> colonies, List<Pilot> pilots, long expired, long soon,
            List<LinkedCharacter> withoutPermission, List<String> waiting, List<String> failed,
            List<Reading> readings) {
    }

    private final ColonyRepository repository;
    private final LinkedCharacters characters;
    private final SdeService sde;
    private final Clock clock = Clock.systemUTC();

    private final ApplicationEventPublisher events;

    ColonyOverview(ColonyRepository repository, LinkedCharacters characters, SdeService sde,
            ApplicationEventPublisher events) {
        this.events = events;
        this.repository = repository;
        this.characters = characters;
        this.sde = sde;
    }

    /** Also asks for a fresh read, which the background task makes when it next looks. */
    public Page of(Viewer viewer) {
        if (!characters.featuresOn(viewer).contains(Feature.PLANETARY)) {
            return new Page(false, List.of(), List.of(), 0, 0, List.of(), List.of(), List.of(), List.of());
        }
        var now = clock.instant();
        repository.queueRead(viewer, now.minus(CACHE_TIME));
        var all = characters.of(viewer);
        var names = all.stream().collect(Collectors.toMap(LinkedCharacter::id, LinkedCharacter::name));
        var lacking = all.stream().filter(character -> character.needsReauthorization()
                || !character.scopes().contains(EsiClient.PLANETS_SCOPE)).toList();
        var reads = repository.reads(viewer);
        var waiting = all.stream().filter(character -> !lacking.contains(character))
                .filter(character -> !reads.containsKey(character.id()) || !reads.get(character.id()).listed())
                .map(LinkedCharacter::name).toList();
        var failed = all.stream().filter(character -> !lacking.contains(character))
                .filter(character -> reads.containsKey(character.id()) && reads.get(character.id()).problem() != null)
                .map(LinkedCharacter::name).toList();

        var recipes = sde.planetarySchematics().values().stream()
                .collect(Collectors.toMap(PlanetarySchematic::id, Function.identity()));
        record At(UUID character, long planet) {
        }
        var pins = repository.pins(viewer).stream()
                .collect(Collectors.groupingBy(pin -> new At(pin.characterId(), pin.planetId())));
        var stored = repository.stored(viewer).stream()
                .collect(Collectors.groupingBy(row -> new At(row.characterId(), row.planetId()),
                        Collectors.toMap(ColonyRepository.Stored::typeId, ColonyRepository.Stored::amount)));
        var colonies = new ArrayList<Colony>();
        for (var colony : repository.colonies(viewer)) {
            var name = names.get(colony.characterId());
            if (name == null) {
                continue;
            }
            colonies.add(colony(name, colony,
                    pins.getOrDefault(new At(colony.characterId(), colony.planetId()), List.of()), recipes,
                    stored.getOrDefault(new At(colony.characterId(), colony.planetId()), Map.of()), now));
        }
        colonies.sort(Comparator.comparing(Colony::firstExpiry).thenComparing(Colony::character)
                .thenComparing(Colony::planet));
        var extractors = colonies.stream().flatMap(colony -> colony.extractors().stream()).toList();
        return new Page(true, colonies, pilots(colonies, now), extractors.stream().filter(Extractor::expired).count(),
                extractors.stream().filter(Extractor::soon).count(), lacking, waiting, failed,
                readings(all.stream().filter(character -> !lacking.contains(character)).toList(), reads, now));
    }

    /** The colonies by character, in the order given: a character comes where its first colony does. */
    private static List<Pilot> pilots(List<Colony> colonies, Instant now) {
        return colonies.stream()
                .collect(Collectors.groupingBy(Colony::characterId, LinkedHashMap::new, Collectors.toList()))
                .values().stream().map(own -> {
                    var soonest = own.stream().flatMap(colony -> colony.extractors().stream())
                            .min(Comparator.comparing(Extractor::expires)).orElse(null);
                    var changed = own.stream().map(Colony::changed).max(Comparator.naturalOrder()).orElseThrow();
                    return new Pilot(own.getFirst().characterId(), own.getFirst().character(), soonest, changed,
                            Span.between(changed, now), own);
                }).toList();
    }

    /** Asks for one character to be read now. Does nothing when it may not be yet. */
    public void refresh(Viewer viewer, UUID characterId) {
        var now = clock.instant();
        if (characters.featuresOn(viewer).contains(Feature.PLANETARY)
                && repository.queueRead(viewer, characterId, now, now.minus(CACHE_TIME))) {
            events.publishEvent(new ColonyReadAsked());
        }
    }

    private static List<Reading> readings(List<LinkedCharacter> readable, Map<UUID, ColonyRepository.Read> reads,
            Instant now) {
        return readable.stream()
                .filter(character -> reads.containsKey(character.id()) && reads.get(character.id()).listed())
                .map(character -> {
                    var read = reads.get(character.id());
                    var fine = read.problem() == null;
                    return new Reading(character.id(), character.name(),
                            fine ? Duration.between(read.readAt(), now).toMinutes() : null,
                            fine && read.readAt().isBefore(now.minus(CACHE_TIME)), read.readAt());
                })
                .sorted(Comparator.comparing(Reading::character, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private Colony colony(String character, ColonyRepository.Colony colony, List<ColonyRepository.Pin> pins,
            Map<Integer, PlanetarySchematic> recipes, Map<Integer, Long> stored, Instant now) {
        var running = pins.stream().filter(pin -> pin.productTypeId() != null && pin.cycleSeconds() != null
                && pin.quantityPerCycle() != null && pin.installed() != null && pin.expires() != null).toList();
        var extractors = new ArrayList<Extractor>();
        for (var pin : running) {
            var expired = !pin.expires().isAfter(now);
            var hours = Duration.between(pin.installed(), pin.expires()).toSeconds() / 3600.0;
            extractors.add(new Extractor(name(new TypeId(pin.productTypeId())), pin.expires(),
                    Span.between(now, pin.expires()), expired, !expired && pin.expires().isBefore(now.plus(SOON)),
                    hours > 0 ? Math.round(total(pin) / hours) : 0));
        }
        extractors.sort(Comparator.comparing(Extractor::expires).thenComparing(Extractor::product));

        var bySchematic = pins.stream().filter(pin -> pin.schematicId() != null)
                .collect(Collectors.groupingBy(ColonyRepository.Pin::schematicId, Collectors.counting()));
        var factories = bySchematic.entrySet().stream()
                .map(entry -> new Factories(recipes.containsKey(entry.getKey())
                        ? name(recipes.get(entry.getKey()).output()) : "#" + entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing(Factories::product)).toList();
        var lastCycled = extractors.isEmpty()
                ? pins.stream().filter(pin -> pin.schematicId() != null).map(ColonyRepository.Pin::lastCycleStart)
                        .filter(Objects::nonNull).max(Comparator.naturalOrder())
                        .map(at -> LocalDate.ofInstant(at, ZoneOffset.UTC)).orElse(null)
                : null;

        return new Colony(colony.characterId(), character,
                sde.solarSystem(colony.solarSystemId()).map(system -> system.name())
                        .orElse(String.valueOf(colony.solarSystemId())),
                sde.celestialName(colony.planetId()).orElse(String.valueOf(colony.planetId())), colony.planetType(),
                extractors, factories, bySchematic.values().stream().mapToLong(Long::longValue).sum(), lastCycled,
                fed(running, bySchematic, recipes), colony.lastUpdate(), Span.between(colony.lastUpdate(), now),
                shortages(running, bySchematic, recipes, stored, colony.lastUpdate()));
    }

    private static long total(ColonyRepository.Pin pin) {
        var cycles = Duration.between(pin.installed(), pin.expires()).toSeconds() / pin.cycleSeconds();
        return Extraction.total(pin.quantityPerCycle(), pin.cycleSeconds(), cycles);
    }

    /** The resource that runs out first decides: its programs' yield against what the factories take of it an hour. */
    private static Fed fed(List<ColonyRepository.Pin> running, Map<Integer, Long> factories,
            Map<Integer, PlanetarySchematic> recipes) {
        Fed first = null;
        var byResource = running.stream().collect(Collectors.groupingBy(ColonyRepository.Pin::productTypeId));
        for (var resource : byResource.entrySet()) {
            double anHour = takenAnHour(resource.getKey(), factories, recipes);
            if (anHour == 0) {
                continue;
            }
            var yield = resource.getValue().stream().mapToLong(ColonyOverview::total).sum();
            var program = resource.getValue().stream()
                    .mapToLong(pin -> Duration.between(pin.installed(), pin.expires()).toSeconds()).max().orElse(0);
            var fed = new Fed(yield / anHour / 24, program / 86400.0);
            if (first == null || fed.days() < first.days()) {
                first = fed;
            }
        }
        return first;
    }

    private static double takenAnHour(int resource, Map<Integer, Long> factories,
            Map<Integer, PlanetarySchematic> recipes) {
        double anHour = 0;
        for (var factory : factories.entrySet()) {
            var recipe = recipes.get(factory.getKey());
            if (recipe == null) {
                continue;
            }
            for (var input : recipe.inputs()) {
                if (input.material().value() == resource) {
                    anHour += factory.getValue() * input.quantity() * 3600.0 / recipe.cycleSeconds();
                }
            }
        }
        return anHour;
    }

    /**
     * The raw resources the factories use that run out before the restart, including one nothing extracts. What was
     * stored is as of when ESI last worked the colony out.
     */
    private List<Shortage> shortages(List<ColonyRepository.Pin> running, Map<Integer, Long> factories,
            Map<Integer, PlanetarySchematic> recipes, Map<Integer, Long> stored, Instant worked) {
        var commodities = sde.planetaryCommodities();
        var used = factories.keySet().stream().filter(recipes::containsKey)
                .flatMap(id -> recipes.get(id).inputs().stream()).map(input -> input.material())
                .filter(type -> commodities.containsKey(type) && commodities.get(type).tier() == 0)
                .map(TypeId::value).collect(Collectors.toSet());
        // the extractors are restarted together; once that is overdue, ask whether what is left covers another run
        var restart = running.stream().map(ColonyRepository.Pin::installed).max(Comparator.naturalOrder())
                .map(installed -> installed.plus(RUN)).filter(at -> at.isAfter(worked)).orElse(worked.plus(RUN));
        var hours = Duration.between(worked, restart).toSeconds() / 3600.0;
        var result = new ArrayList<Shortage>();
        for (int resource : used) {
            long held = stored.getOrDefault(resource, 0L);
            // what has already been made of it counts as the raw resource that went into it
            for (var recipe : recipes.values()) {
                if (factories.containsKey(recipe.id()) && recipe.inputs().size() == 1
                        && recipe.inputs().getFirst().material().value() == resource) {
                    held += stored.getOrDefault(recipe.output().value(), 0L) * recipe.inputs().getFirst().quantity()
                            / recipe.quantity();
                }
            }
            long toCome = running.stream().filter(pin -> pin.productTypeId() == resource)
                    .mapToLong(pin -> total(pin) - totalBy(pin, worked)).sum();
            long missing = Shortfall.units(takenAnHour(resource, factories, recipes), hours, held, toCome);
            if (missing > 0) {
                result.add(new Shortage(name(new TypeId(resource)), missing, held));
            }
        }
        result.sort(Comparator.comparing(Shortage::resource));
        return result;
    }

    private static long totalBy(ColonyRepository.Pin pin, Instant at) {
        var until = at.isBefore(pin.expires()) ? at : pin.expires();
        var cycles = Math.max(0, Duration.between(pin.installed(), until).toSeconds()) / pin.cycleSeconds();
        return Extraction.total(pin.quantityPerCycle(), pin.cycleSeconds(), cycles);
    }

    private String name(TypeId type) {
        return sde.itemType(type).map(item -> item.name()).orElse("#" + type.value());
    }
}
