package com.eveassist.planetary.internal.application;

import com.eveassist.characters.Feature;
import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.esi.EsiClient;
import com.eveassist.identity.Viewer;
import com.eveassist.planetary.internal.domain.Extraction;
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

    /**
     * One colony. {@code lastCycled} is when a factory of it last began a cycle, for a colony with no extractor, and
     * {@code fed} is null where no factory uses what is extracted.
     */
    public record Colony(String character, String system, String planet, String planetType, List<Extractor> extractors,
            List<Factories> factories, long factoryCount, LocalDate lastCycled, Fed fed, Instant changed,
            Span changedAgo) {

        private Instant firstExpiry() {
            return extractors.stream().map(Extractor::expires).filter(Objects::nonNull)
                    .min(Comparator.naturalOrder()).orElse(Instant.MAX);
        }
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
    public record Page(boolean on, List<Colony> colonies, long expired, long soon,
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
            return new Page(false, List.of(), 0, 0, List.of(), List.of(), List.of(), List.of());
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
        var colonies = new ArrayList<Colony>();
        for (var colony : repository.colonies(viewer)) {
            var name = names.get(colony.characterId());
            if (name == null) {
                continue;
            }
            colonies.add(colony(name, colony,
                    pins.getOrDefault(new At(colony.characterId(), colony.planetId()), List.of()), recipes, now));
        }
        colonies.sort(Comparator.comparing(Colony::firstExpiry).thenComparing(Colony::character)
                .thenComparing(Colony::planet));
        var extractors = colonies.stream().flatMap(colony -> colony.extractors().stream()).toList();
        return new Page(true, colonies, extractors.stream().filter(Extractor::expired).count(),
                extractors.stream().filter(Extractor::soon).count(), lacking, waiting, failed,
                readings(all.stream().filter(character -> !lacking.contains(character)).toList(), reads, now));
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
            Map<Integer, PlanetarySchematic> recipes, Instant now) {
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

        return new Colony(character,
                sde.solarSystem(colony.solarSystemId()).map(system -> system.name())
                        .orElse(String.valueOf(colony.solarSystemId())),
                sde.celestialName(colony.planetId()).orElse(String.valueOf(colony.planetId())), colony.planetType(),
                extractors, factories, bySchematic.values().stream().mapToLong(Long::longValue).sum(), lastCycled,
                fed(running, bySchematic, recipes), colony.lastUpdate(), Span.between(colony.lastUpdate(), now));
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
            double anHour = 0;
            for (var factory : factories.entrySet()) {
                var recipe = recipes.get(factory.getKey());
                if (recipe == null) {
                    continue;
                }
                for (var input : recipe.inputs()) {
                    if (input.material().value() == resource.getKey()) {
                        anHour += factory.getValue() * input.quantity() * 3600.0 / recipe.cycleSeconds();
                    }
                }
            }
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

    private String name(TypeId type) {
        return sde.itemType(type).map(item -> item.name()).orElse("#" + type.value());
    }
}
