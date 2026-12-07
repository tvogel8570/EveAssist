package com.eveassist.market.internal;

import com.eveassist.esi.EsiClient;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.PublicContractItem;
import com.eveassist.logging.LogContext;
import com.eveassist.market.BpcQuote;
import com.eveassist.market.ContractRefresh;
import com.eveassist.market.ContractStatus;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Reads the public contracts of a region and prices blueprint copies from them. Not transactional: no database
 * connection is held while ESI is being asked.
 */
@Service
public class ContractPrices {

    private static final Logger log = LoggerFactory.getLogger(ContractPrices.class);

    /** The Forge, the region whose contracts are read. */
    public static final int THE_FORGE = 10000002;

    private final ContractRepository contracts;
    private final LastBpcPriceRepository lastPrices;
    private final OrderRepository orders;
    private final EsiClient esi;
    private final SdeService sde;
    private final Clock clock;

    ContractPrices(ContractRepository contracts, LastBpcPriceRepository lastPrices, OrderRepository orders, EsiClient esi,
                   SdeService sde, Clock clock) {
        this.sde = sde;
        this.contracts = contracts;
        this.lastPrices = lastPrices;
        this.orders = orders;
        this.esi = esi;
        this.clock = clock;
    }

    /** The most contracts whose lines are asked for at once. The stop check comes between two of these. */
    public static final int CHUNK = 40;

    /**
     * Brings the stored contracts of the region up to date, then reads the lines of up to {@code maxContracts} new
     * contracts, newest first. A region has many thousands, so the first refresh leaves most of them pending and each
     * later one reads more.
     * <p>
     * This is the whole refresh somebody asked for, so a problem is warned about here. The loader, which reads batch
     * after batch, calls {@link #refresh(int, int, BooleanSupplier)} and warns once for its run.
     */
    public ContractRefresh refresh(int regionId, int maxContracts) {
        var done = refresh(regionId, maxContracts, () -> false);
        if (!done.problems().isEmpty()) {
            log.warn("{}", EsiResult.failureLine("public contracts", done.problems().getFirst()));
        }
        recordLastPrices(regionId);
        return done;
    }

    /** The ME and TE whose last prices are kept: those an analysis asks for. */
    static final int KEPT_ME = 0;
    static final int KEPT_TE = 0;

    /**
     * Keeps the price of every blueprint copy the region's stored contracts offer now, at ME 0 / TE 0, so that it can be
     * used after its contracts have gone. A blueprint they no longer offer keeps the price it had.
     *
     * @return how many blueprints were priced
     */
    public int recordLastPrices(int regionId) {
        var started = System.nanoTime();
        var quotes = bpcPrices(regionId, contracts.copyTypes(regionId, clock.instant()).stream().map(TypeId::new).toList(),
                KEPT_ME, KEPT_TE);
        lastPrices.record(regionId, quotes.values());
        log.info("Kept the last contract price of {} blueprint copies in {} ms", quotes.size(),
                (System.nanoTime() - started) / 1_000_000);
        return quotes.size();
    }

    /** The last price kept for each blueprint at this ME and TE, however old. A blueprint never priced has no entry. */
    public Map<TypeId, BpcQuote> lastBpcPrices(int regionId, Collection<TypeId> blueprints, int me, int te) {
        return lastPrices.read(regionId, blueprints, me, te);
    }

    /**
     * As {@link #refresh(int, int)}, reading the lines {@value #CHUNK} contracts at a time and saving each chunk before
     * the next. {@code stopRequested} is asked before every chunk, so a stop waits for at most one chunk of ESI calls
     * and what was read is kept.
     */
    public ContractRefresh refresh(int regionId, int maxContracts, BooleanSupplier stopRequested) {
        var problems = new ArrayList<String>();
        int added = 0;
        var list = esi.publicContracts(regionId);
        switch (list.outcome()) {
            case UPDATED -> added = contracts.sync(regionId, list.data(), clock.instant());
            case UNCHANGED -> contracts.confirm(regionId, clock.instant());
            case FAILED -> problems.add(list.problem());
        }
        var ids = contracts.pending(regionId, maxContracts);
        int read = 0;
        int gone = 0;
        for (int from = 0; from < ids.size() && !stopRequested.getAsBoolean(); from += CHUNK) {
            var asked = new HashMap<Long, Future<EsiResult<List<PublicContractItem>>>>();
            try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
                for (var id : ids.subList(from, Math.min(from + CHUNK, ids.size()))) {
                    asked.put(id, threads.submit(LogContext.wrap(() -> esi.publicContractItems(id))));
                }
            }
            for (var entry : asked.entrySet()) {
                var result = result(entry.getValue());
                if (result.outcome() == EsiResult.Outcome.FAILED) {
                    if (!problems.contains(result.problem())) {
                        problems.add(result.problem());
                    }
                } else if (result.data() == null || result.data().isEmpty()) {
                    // expired, accepted, or one ESI has no lines for. It stays, read and without lines, so that a sync
                    // does not add it again while the list still shows it
                    log.info("ESI had no lines for public contract {} (empty answer, 204 or 403); kept as read with no lines",
                            entry.getKey());
                    contracts.saveItems(entry.getKey(), List.of(), new ContractFlags(false, false));
                    gone++;
                } else {
                    contracts.saveItems(entry.getKey(), result.data(), ContractFlags.of(result.data(), sde::isAbyssal));
                    read++;
                }
            }
        }
        return new ContractRefresh(added, read, gone, contracts.pendingCount(regionId), problems);
    }

    /** The price per run of a blueprint copy with this ME and TE. Empty when no stored contract offers one. */
    public Optional<BpcQuote> bpcPrice(int regionId, TypeId blueprint, int me, int te) {
        return Optional.ofNullable(bpcPrices(regionId, List.of(blueprint), me, te).get(blueprint));
    }

    /**
     * As {@link #bpcPrice} for many blueprints, reading the contracts and the Jita prices once for all of them. A
     * blueprint no stored contract offers has no entry.
     */
    public Map<TypeId, BpcQuote> bpcPrices(int regionId, Collection<TypeId> blueprints, int me, int te) {
        if (blueprints.isEmpty()) {
            return Map.of();
        }
        var now = clock.instant();
        var stored = contracts.contractsWithCopyOf(regionId, blueprints.stream().map(TypeId::value).toList(), now);
        var otherTypes = new HashSet<TypeId>();
        stored.forEach(contract -> contract.lines().stream().filter(line -> !line.copy())
                .forEach(line -> otherTypes.add(new TypeId(line.typeId()))));
        var jita = PriceQuoting.quotes(otherTypes, orders);
        var offers = stored.stream()
                .flatMap(contract -> BpcOffers.of(contract, type -> {
                    var quote = jita.get(new TypeId(type));
                    return quote == null ? null : quote.sell();
                }).stream())
                .collect(Collectors.groupingBy(BpcOffer::typeId));
        var asOf = contracts.fetchedAt(regionId).orElse(now);
        var result = new HashMap<TypeId, BpcQuote>();
        for (var blueprint : blueprints) {
            BpcPricing.quote(blueprint, me, te, offers.getOrDefault(blueprint.value(), List.of()), PriceRule.DEFAULT_SHARE, asOf)
                    .ifPresent(quote -> result.put(blueprint, quote));
        }
        return result;
    }

    public ContractStatus status(int regionId) {
        var setAside = contracts.setAside(regionId);
        return new ContractStatus(contracts.fetchedAt(regionId).orElse(null), contracts.pendingCount(regionId), setAside[0],
                setAside[1]);
    }

    private static EsiResult<List<PublicContractItem>> result(Future<EsiResult<List<PublicContractItem>>> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return EsiResult.failed("Interrupted while asking ESI");
        } catch (java.util.concurrent.ExecutionException e) {
            return EsiResult.failed("ESI call failed: " + e.getCause());
        }
    }
}
