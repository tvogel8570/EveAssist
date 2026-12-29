package com.eveassist.trading.internal;

import com.eveassist.esi.CharacterMarketOrder;
import com.eveassist.esi.EsiClient;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.WalletJournalEntry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * Reads one character's orders and wallet from ESI and stores them, for the Market page and for the poller alike.
 * It takes no viewer: the caller says whose character it is. ESI's client does not ask again before a route's cache time.
 */
@Component
public class OrderFetch {

    /** The scopes a character needs to be read. */
    public static final Set<String> SCOPES = Set.of(EsiClient.CHARACTER_ORDERS_SCOPE, EsiClient.CHARACTER_WALLET_SCOPE);
    /** How soon to try again after a route failed. */
    static final Duration RETRY = Duration.ofMinutes(10);
    /** The journal's entries that concern trading; the rest of a wallet is nobody's business here. */
    private static final Set<String> MARKET_REF_TYPES =
            Set.of("brokers_fee", "transaction_tax", "market_transaction", "market_escrow", "market_provider_tax");

    private static final Logger log = LoggerFactory.getLogger(OrderFetch.class);

    private final EsiClient esi;
    private final CharacterOrderRepository orders;
    private final Clock clock;
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();

    OrderFetch(EsiClient esi, CharacterOrderRepository orders, Clock clock) {
        this.esi = esi;
        this.orders = orders;
        this.clock = clock;
    }

    public boolean isRunning(UUID characterId) {
        return running.contains(characterId);
    }

    /** Marks the character as being read; false when it is already. A true answer must be followed by {@link #run}. */
    public boolean claim(UUID characterId) {
        return running.add(characterId);
    }

    /** Reads everything for a claimed character and releases it. Returns when ESI next has something newer. */
    public Instant run(UUID characterId, long eveCharacterId) {
        try {
            var next = fetch(characterId, eveCharacterId, Kind.ORDERS, () -> esi.characterOrders(eveCharacterId),
                    (rows, now) -> orders.storeOpen(characterId, personal(rows), now));
            next = earlier(next, fetch(characterId, eveCharacterId, Kind.HISTORY,
                    () -> esi.characterOrderHistory(eveCharacterId),
                    (rows, now) -> orders.storeHistory(characterId, personal(rows), now)));
            next = earlier(next, fetch(characterId, eveCharacterId, Kind.TRANSACTIONS,
                    () -> esi.characterTransactions(eveCharacterId, orders.newestTransaction(characterId)),
                    (rows, now) -> orders.storeTransactions(characterId,
                            rows.stream().filter(t -> t.personal()).toList(), now)));
            return earlier(next, fetch(characterId, eveCharacterId, Kind.JOURNAL, () -> esi.characterJournal(eveCharacterId),
                    (rows, now) -> orders.storeJournal(characterId, market(rows), now)));
        } finally {
            running.remove(characterId);
        }
    }

    private <T> Instant fetch(UUID characterId, long eveCharacterId, Kind kind, Supplier<EsiResult<List<T>>> read,
            BiConsumer<List<T>, Instant> store) {
        var now = clock.instant();
        try {
            var previous = orders.state(characterId, kind).orElse(null);
            var result = read.get();
            if (result.outcome() == EsiResult.Outcome.UNCHANGED && (previous == null || previous.changedAt() == null)) {
                // nothing was ever stored, so "unchanged" cannot be true
                esi.forgetCharacterMarket(eveCharacterId);
                result = read.get();
            }
            switch (result.outcome()) {
                case UPDATED -> {
                    noteGap(characterId, kind, previous, now);
                    store.accept(result.data(), now);
                }
                case UNCHANGED -> orders.unchanged(characterId, kind, now);
                case FAILED -> {
                    log.warn("{}", EsiResult.failureLine(kind.stored().toLowerCase(java.util.Locale.ROOT)
                            + " of character " + characterId, result.problem()));
                    orders.failed(characterId, kind, now, result.problem());
                    return now.plus(RETRY);
                }
            }
            return result.expires() == null ? now.plus(RETRY) : result.expires();
        } catch (DataIntegrityViolationException gone) {
            log.debug("A character was removed during its market fetch");
        } catch (RuntimeException e) {
            log.warn("Fetching the market data of a character failed: {}", e.getClass().getSimpleName(), e);
            // the answer may be remembered and not stored: forget it, so that the next read is the whole list
            esi.forgetCharacterMarket(eveCharacterId);
            orders.failed(characterId, kind, now, "The fetch failed unexpectedly");
        }
        return now.plus(RETRY);
    }

    private void noteGap(UUID characterId, Kind kind, CharacterOrderRepository.FetchState previous, Instant now) {
        if (kind.kept() == null || previous == null || previous.fetchedAt() == null) {
            return;
        }
        var oldestEsiHas = now.minus(kind.kept());
        if (previous.fetchedAt().isBefore(oldestEsiHas)) {
            orders.addGap(characterId, kind, previous.fetchedAt(), oldestEsiHas);
        }
    }

    private static List<CharacterMarketOrder> personal(List<CharacterMarketOrder> rows) {
        return rows.stream().filter(order -> !order.corporation()).toList();
    }

    private static List<WalletJournalEntry> market(List<WalletJournalEntry> rows) {
        return rows.stream().filter(entry -> MARKET_REF_TYPES.contains(entry.refType())).toList();
    }

    private static Instant earlier(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
