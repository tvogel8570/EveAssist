package com.eveassist.trading.internal;

import com.eveassist.characters.Feature;
import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.Viewer;
import com.eveassist.logging.LogContext;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** What the Market page shows a signed-in user, and what they can ask of it. */
@Service
public class MarketOrdersService {

    public enum Phase {
        NEVER, RUNNING, CURRENT, FAILED, NEEDS_REAUTHORIZATION, MISSING_SCOPE
    }

    public record CharacterStatus(UUID characterId, String name, Phase phase, Instant fetchedAt, boolean background) {
    }

    public record Order(String character, CharacterOrderRepository.OpenOrder order) {
    }

    public record Gap(String character, CharacterOrderRepository.Gap gap) {
    }

    public record View(boolean featureOn, List<CharacterStatus> characters, List<Order> orders, List<Gap> gaps) {

        public boolean running() {
            return characters.stream().anyMatch(character -> character.phase() == Phase.RUNNING);
        }
    }

    private final LinkedCharacters linked;
    private final OrderFetch fetch;
    private final CharacterOrderRepository orders;
    private final TradingConsentRepository consent;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    MarketOrdersService(LinkedCharacters linked, OrderFetch fetch, CharacterOrderRepository orders,
            TradingConsentRepository consent) {
        this.linked = linked;
        this.fetch = fetch;
        this.orders = orders;
        this.consent = consent;
    }

    /** Queues a read of each of the viewer's characters that can be read, without waiting for ESI. */
    public void refresh(Viewer viewer) {
        if (!linked.featuresOn(viewer).contains(Feature.MARKET_ORDERS)) {
            return;
        }
        for (var character : linked.of(viewer)) {
            if (canRead(character) && fetch.claim(character.id())) {
                executor.execute(() -> {
                    try (var ignored = LogContext.startRun(LogContext.Task.MARKET_ORDER_FETCH)) {
                        fetch.run(character.id(), character.eveCharacterId());
                    }
                });
            }
        }
    }

    public View view(Viewer viewer) {
        var on = linked.featuresOn(viewer).contains(Feature.MARKET_ORDERS);
        var characters = linked.of(viewer);
        if (!on) {
            return new View(false, List.of(), List.of(), List.of());
        }
        var ids = characters.stream().map(LinkedCharacter::id).toList();
        var names = characters.stream().collect(Collectors.toMap(LinkedCharacter::id, LinkedCharacter::name));
        var states = orders.states(ids).stream()
                .collect(Collectors.groupingBy(CharacterOrderRepository.FetchState::characterId));
        var background = consent.turnedOn(ids);
        var statuses = characters.stream()
                .map(character -> status(character, states, background.contains(character.id()))).toList();
        return new View(true, statuses,
                orders.openOrders(ids).stream().map(order -> new Order(names.get(order.characterId()), order)).toList(),
                orders.gaps(ids).stream().map(gap -> new Gap(names.get(gap.characterId()), gap)).toList());
    }

    /** Turns background collection on or off for one of the viewer's own characters. False when it is not one. */
    public boolean setBackground(Viewer viewer, UUID characterId, boolean on) {
        var own = linked.of(viewer).stream().anyMatch(character -> character.id().equals(characterId));
        if (!own) {
            return false;
        }
        if (on) {
            consent.turnOn(characterId);
        } else {
            consent.turnOff(characterId);
        }
        return true;
    }

    private CharacterStatus status(LinkedCharacter character,
            Map<UUID, List<CharacterOrderRepository.FetchState>> states, boolean background) {
        var own = states.getOrDefault(character.id(), List.of());
        // the age of the open orders is what the table's age is
        var fetchedAt = own.stream().filter(state -> state.kind() == Kind.ORDERS)
                .map(CharacterOrderRepository.FetchState::fetchedAt).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);
        Phase phase;
        if (character.needsReauthorization()) {
            phase = Phase.NEEDS_REAUTHORIZATION;
        } else if (!character.scopes().containsAll(OrderFetch.SCOPES)) {
            phase = Phase.MISSING_SCOPE;
        } else if (fetch.isRunning(character.id())) {
            phase = Phase.RUNNING;
        } else if (own.stream().anyMatch(state -> state.problem() != null)) {
            phase = Phase.FAILED;
        } else {
            phase = fetchedAt == null ? Phase.NEVER : Phase.CURRENT;
        }
        return new CharacterStatus(character.id(), character.name(), phase, fetchedAt, background);
    }

    private static boolean canRead(LinkedCharacter character) {
        return !character.needsReauthorization() && character.scopes().containsAll(OrderFetch.SCOPES);
    }

    @PreDestroy
    void stop() {
        executor.close();
    }
}
