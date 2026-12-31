package com.eveassist.esi.internal;

import com.eveassist.esi.AccessTokens;
import com.eveassist.esi.TokenGrant;
import com.eveassist.esi.CharacterAffiliation;
import com.eveassist.esi.CharacterAsset;
import com.eveassist.esi.CharacterColony;
import com.eveassist.esi.ColonyPin;
import com.eveassist.esi.CharacterBlueprint;
import com.eveassist.esi.CorporationJob;
import com.eveassist.esi.CharacterNotification;
import com.eveassist.esi.EsiClient;
import com.eveassist.esi.StructureLookup;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.MarketHistoryDay;
import com.eveassist.esi.MarketOrder;
import com.eveassist.esi.WalletTransaction;
import com.eveassist.esi.WalletJournalEntry;
import com.eveassist.esi.CharacterMarketOrder;
import com.eveassist.esi.MarketPrice;
import com.eveassist.esi.PublicContract;
import com.eveassist.esi.PublicContractItem;
import com.eveassist.logging.LogContext;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * The production {@link EsiClient}. Follows the ESI documentation: a User-Agent with an email, a compatibility date,
 * no call before {@code Expires}, {@code If-None-Match} afterwards, pages that must share one {@code Last-Modified},
 * and the limits in {@link EsiLimiter}. Never retries inside a call: a failure is returned and the caller tries later.
 */
@Component
class HttpEsiClient implements EsiClient {

    private static final Logger log = LoggerFactory.getLogger(HttpEsiClient.class);
    private static final String MARKET_ORDER_GROUP = "market-order";
    private static final String MARKET_PRICE_GROUP = "market-price";
    /** ESI's OpenAPI spec names no rate-limit group for this route, so only the error limit applies. */
    private static final String MARKET_HISTORY_GROUP = "market-history";
    /** 1,800 tokens per 15 minutes per character, from ESI's OpenAPI spec. */
    private static final String CHARACTER_ASSET_GROUP = "char-asset";
    private static final String CHARACTER_INDUSTRY_GROUP = "char-industry";
    /** ESI's OpenAPI spec names no rate-limit group for this route, so only the error limit applies. */
    private static final String STRUCTURE_GROUP = "universe-structure";
    /** 1,800 tokens per 15 minutes per corporation, from ESI's OpenAPI spec. */
    private static final String CORPORATION_ASSET_GROUP = "corp-asset";
    private static final String CORPORATION_INDUSTRY_GROUP = "corp-industry";
    /** The spec puts the divisions route in the wallet group (300 tokens per 15 minutes). */
    private static final String CORPORATION_DIVISIONS_GROUP = "corp-wallet";
    private static final String CHARACTER_DETAIL_GROUP = "char-detail";
    /** 15 requests per 15 minutes per character, from ESI's OpenAPI spec and its response headers. */
    private static final String CHARACTER_NOTIFICATION_GROUP = "char-notification";
    /** The spec names no group for the public character and corporation routes, so only the error limit applies. */
    private static final String PUBLIC_DETAIL_GROUP = "public-detail";
    /** ESI's OpenAPI spec names no rate-limit group for the public contract routes, so only the error limit applies. */
    private static final String PUBLIC_CONTRACT_GROUP = "contracts-public";
    /** ESI gives the order routes no rate-limit group: the name only keeps their pauses apart. */
    private static final String CHARACTER_ORDER_GROUP = "char-orders";
    private static final String CHARACTER_WALLET_GROUP = "char-wallet";
    /** Used when ESI sends neither {@code Expires} nor {@code max-age}. */
    private static final Duration FALLBACK_CACHE_TIME = Duration.ofMinutes(5);
    private static final Pattern MAX_AGE = Pattern.compile("max-age=(\\d+)");

    private final RestClient http;
    private final EsiCache cache;
    private final EsiLimiter limiter;
    private final Clock clock;
    private final Semaphore simultaneous;
    private final AccessTokens tokens;

    HttpEsiClient(RestClient.Builder builder, EsiProperties properties, EsiCache cache, EsiLimiter limiter,
                  Clock clock) {
        this(builder, properties, cache, limiter, clock, new NoAccessTokens());
    }

    @Autowired
    HttpEsiClient(RestClient.Builder builder, EsiProperties properties, EsiCache cache, EsiLimiter limiter,
                  Clock clock, AccessTokens tokens) {
        this.tokens = tokens;
        this.http = builder.baseUrl(properties.baseUrl())
                .defaultHeader(HttpHeaders.USER_AGENT, userAgent(properties))
                .defaultHeader("X-Compatibility-Date", properties.compatibilityDate())
                .defaultHeader(HttpHeaders.ACCEPT, "application/json")
                .build();
        this.cache = cache;
        this.limiter = limiter;
        this.clock = clock;
        this.simultaneous = new Semaphore(properties.maxConcurrent());
        if (properties.contactEmail().isBlank()) {
            log.warn("eveassist.esi.contact-email is not set (ESI_CONTACT_EMAIL): ESI strongly prefers an email in the User-Agent");
        }
    }

    @Override
    public EsiResult<List<MarketOrder>> marketOrders(int regionId, int typeId) {
        return paged(MARKET_ORDER_GROUP, "/markets/%d/orders?type_id=%d".formatted(regionId, typeId), true, false,
                new ParameterizedTypeReference<List<EsiOrder>>() { })
                .map(orders -> orders.stream().map(HttpEsiClient::toMarketOrder).toList());
    }

    @Override
    public EsiResult<List<MarketOrder>> regionMarketOrders(
            int regionId, Predicate<MarketOrder> keep, int atOnce, BooleanSupplier stop) {
        var path = wholeBook(regionId);
        var key = path.substring(1);
        var stored = cache.find(key);
        if (stored.isPresent() && stored.get().expires().isAfter(clock.instant())) {
            return EsiResult.unchanged(stored.get().expires(), stored.get().lastModified());
        }
        var type = new ParameterizedTypeReference<List<EsiOrder>>() { };
        var etag = stored.map(EsiCache.Entry::etag).orElse(null);
        var started = System.nanoTime();
        var first = get(MARKET_ORDER_GROUP, path + "&page=1", etag, type, null);
        if (first.problem() != null) {
            return EsiResult.failed(first.problem());
        }
        if (first.status() == 304 && stored.isPresent()) {
            return stillCurrent(key, stored.get(), first.headers());
        }
        if (first.status() != 200) {
            return EsiResult.failed("ESI answered " + first.status() + " for " + key);
        }
        var lastModified = first.headers().getLastModified();
        var pages = (int) number(first.headers().getFirst("X-Pages"), 1);
        var problem = new AtomicReference<String>();
        var changed = new AtomicReference<ChangedPage>();
        var read = new ArrayList<Future<List<MarketOrder>>>();
        var slots = new Semaphore(atOnce);
        read.add(CompletableFuture.completedFuture(kept(first.body(), keep)));
        // closing the executor waits for the pages that are being read
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int page = 2; page <= pages; page++) {
                // a slot is taken before the page is started, so nothing more is asked once something has gone wrong
                slots.acquireUninterruptibly();
                if (problem.get() != null || changed.get() != null || stop.getAsBoolean()) {
                    break;
                }
                var uri = path + "&page=" + page;
                var number = page;
                read.add(threads.submit(LogContext.wrap(() -> {
                    try {
                        var next = get(MARKET_ORDER_GROUP, uri, null, type, null);
                        if (next.problem() != null) {
                            problem.compareAndSet(null, next.problem());
                        } else if (next.status() != 200) {
                            problem.compareAndSet(null,
                                    "ESI answered " + next.status() + " for page " + number + " of " + key);
                        } else if (next.headers().getLastModified() != lastModified) {
                            changed.compareAndSet(null, new ChangedPage(number, next.headers()));
                        } else {
                            return kept(next.body(), keep);
                        }
                        return List.of();
                    } finally {
                        slots.release();
                    }
                })));
            }
        }
        if (problem.get() != null) {
            return EsiResult.failed(problem.get());
        }
        if (changed.get() != null) {
            var page = changed.get();
            var newerExpires = expiresOf(page.headers());
            // what is needed to tell why a read crossed from one copy into the next
            log.info("Pages of {} changed: page {} of {} differed, {} ms after the read began. Page 1: Last-Modified {}, "
                            + "Expires {}. Page {}: Last-Modified {}, Expires {}, rate limit tokens left {}",
                    key, page.number(), pages, (System.nanoTime() - started) / 1_000_000,
                    lastModifiedOf(first.headers()), expiresOf(first.headers()), page.number(),
                    lastModifiedOf(page.headers()), newerExpires, page.headers().getFirst("X-Ratelimit-Remaining"));
            return EsiResult.failedUntil("The pages of " + key + " changed while they were being read", newerExpires);
        }
        if (read.size() < pages) {
            return EsiResult.failed("Reading " + key + " was stopped");
        }
        // resultNow throws what a page's task threw, so a page is never silently left out
        var orders = read.stream().flatMap(page -> page.resultNow().stream()).toList();
        var expires = expiresOf(first.headers());
        var modified = lastModified < 0 ? null : Instant.ofEpochMilli(lastModified);
        cache.save(key, new EsiCache.Entry(first.headers().getETag(), modified, expires), clock.instant());
        return EsiResult.updated(orders, expires, modified);
    }

    @Override
    public void forgetRegionMarketOrders(int regionId) {
        cache.forgetPrefix(wholeBook(regionId).substring(1));
    }

    private static String wholeBook(int regionId) {
        return "/markets/%d/orders?order_type=all".formatted(regionId);
    }

    private static List<MarketOrder> kept(List<EsiOrder> page, Predicate<MarketOrder> keep) {
        return page.stream().map(HttpEsiClient::toMarketOrder).filter(keep).toList();
    }

    /** ESI answered 304: the stored copy is current until the new expiry. */
    private <T> EsiResult<T> stillCurrent(String key, EsiCache.Entry stored, HttpHeaders headers) {
        var expires = expiresOf(headers);
        cache.save(key, new EsiCache.Entry(stored.etag(), stored.lastModified(), expires), clock.instant());
        var modified = headers.getLastModified();
        return EsiResult.unchanged(expires, modified < 0 ? stored.lastModified() : Instant.ofEpochMilli(modified));
    }

    @Override
    public EsiResult<List<MarketHistoryDay>> marketHistory(int regionId, int typeId) {
        return paged(MARKET_HISTORY_GROUP, history(regionId, typeId), true, false, false,
                new ParameterizedTypeReference<List<EsiHistoryDay>>() { }, null)
                .map(days -> days.stream().map(day -> new MarketHistoryDay(day.date(), day.average(), day.highest(),
                        day.lowest(), day.volume(), day.orderCount())).toList());
    }

    @Override
    public void forgetMarketHistory(int regionId, int typeId) {
        // the one key, not a prefix: the history of item 34 is a prefix of item 340's
        cache.forget(history(regionId, typeId).substring(1));
    }

    private static Integer errorsLeft(HttpHeaders headers) {
        var text = headers.getFirst("X-ESI-Error-Limit-Remain");
        var left = number(text == null ? "" : text, -1);
        return left < 0 ? null : Math.toIntExact(left);
    }

    private static String history(int regionId, int typeId) {
        return "/markets/%d/history?type_id=%d".formatted(regionId, typeId);
    }

    @Override
    public EsiResult<List<MarketPrice>> marketPrices() {
        // not paginated, so no page parameter is sent (ESI ignores one today, but the spec does not define it for this route)
        return paged(MARKET_PRICE_GROUP, "/markets/prices", true, false, false,
                new ParameterizedTypeReference<List<EsiMarketPrice>>() { }, null)
                .map(prices -> prices.stream().map(HttpEsiClient::toMarketPrice).toList());
    }

    @Override
    public void forgetMarketPrices() {
        cache.forgetPrefix("markets/prices");
    }

    @Override
    public EsiResult<List<PublicContract>> publicContracts(int regionId) {
        return paged(PUBLIC_CONTRACT_GROUP, "/contracts/public/%d".formatted(regionId), true, false,
                new ParameterizedTypeReference<List<EsiContract>>() { })
                .map(contracts -> contracts.stream().map(HttpEsiClient::toPublicContract).toList());
    }

    @Override
    public EsiResult<List<PublicContractItem>> publicContractItems(long contractId) {
        return paged(PUBLIC_CONTRACT_GROUP, "/contracts/public/items/%d".formatted(contractId), false, true,
                new ParameterizedTypeReference<List<EsiContractItem>>() { })
                .map(items -> items.stream().map(HttpEsiClient::toPublicContractItem).toList());
    }

    @Override
    public EsiResult<List<CharacterAsset>> characterAssets(long eveCharacterId) {
        return paged(CHARACTER_ASSET_GROUP, "/characters/%d/assets".formatted(eveCharacterId), true, false,
                new ParameterizedTypeReference<List<EsiAsset>>() { },
                new Auth(eveCharacterId, ASSETS_SCOPE))
                .map(assets -> assets.stream().map(HttpEsiClient::toCharacterAsset).toList());
    }

    @Override
    public EsiResult<List<CharacterBlueprint>> characterBlueprints(long eveCharacterId) {
        return paged(CHARACTER_INDUSTRY_GROUP, "/characters/%d/blueprints".formatted(eveCharacterId), true, false,
                new ParameterizedTypeReference<List<EsiBlueprint>>() { },
                new Auth(eveCharacterId, CHARACTER_BLUEPRINTS_SCOPE))
                .map(blueprints -> blueprints.stream().map(HttpEsiClient::toCharacterBlueprint).toList());
    }

    @Override
    public EsiResult<List<CharacterMarketOrder>> characterOrders(long eveCharacterId) {
        return paged(CHARACTER_ORDER_GROUP, "/characters/%d/orders".formatted(eveCharacterId), true, false, false,
                new ParameterizedTypeReference<List<EsiOwnOrder>>() { },
                new Auth(eveCharacterId, CHARACTER_ORDERS_SCOPE))
                .map(orders -> orders.stream().map(HttpEsiClient::toOwnOrder).toList());
    }

    @Override
    public EsiResult<List<CharacterMarketOrder>> characterOrderHistory(long eveCharacterId) {
        return paged(CHARACTER_ORDER_GROUP, "/characters/%d/orders/history".formatted(eveCharacterId), true, false,
                new ParameterizedTypeReference<List<EsiOwnOrder>>() { },
                new Auth(eveCharacterId, CHARACTER_ORDERS_SCOPE))
                .map(orders -> orders.stream().map(HttpEsiClient::toOwnOrder).toList());
    }

    @Override
    public EsiResult<List<WalletTransaction>> characterTransactions(long eveCharacterId, long newestStored) {
        var path = "/characters/%d/wallet/transactions".formatted(eveCharacterId);
        var auth = new Auth(eveCharacterId, CHARACTER_WALLET_SCOPE);
        var type = new ParameterizedTypeReference<List<EsiTransaction>>() { };
        var newest = paged(CHARACTER_WALLET_GROUP, path, true, false, false, type, auth);
        if (newest.outcome() != EsiResult.Outcome.UPDATED) {
            return newest.map(rows -> List.<WalletTransaction>of());
        }
        var rows = new ArrayList<>(newest.data());
        var oldest = rows.stream().mapToLong(EsiTransaction::transactionId).min();
        while (oldest.isPresent() && oldest.getAsLong() > newestStored) {
            var from = oldest.getAsLong();
            var older = paged(CHARACTER_WALLET_GROUP, path + "?from_id=" + from, false, false, false, type, auth);
            if (older.outcome() != EsiResult.Outcome.UPDATED) {
                // the newest page is remembered already: forget it, or the next read is "unchanged" and these rows are lost
                cache.forget(path.substring(1));
                return EsiResult.failed(older.problem());
            }
            rows.addAll(older.data());
            oldest = older.data().stream().mapToLong(EsiTransaction::transactionId).filter(id -> id < from).min();
        }
        return EsiResult.updated(rows.stream().map(HttpEsiClient::toTransaction).toList(), newest.expires(),
                newest.lastModified());
    }

    @Override
    public EsiResult<List<WalletJournalEntry>> characterJournal(long eveCharacterId) {
        return paged(CHARACTER_WALLET_GROUP, "/characters/%d/wallet/journal".formatted(eveCharacterId), true, false,
                new ParameterizedTypeReference<List<EsiJournalEntry>>() { },
                new Auth(eveCharacterId, CHARACTER_WALLET_SCOPE))
                .map(entries -> entries.stream().map(e -> new WalletJournalEntry(e.id(), e.date(), e.refType(), e.amount(),
                        e.tax(), e.contextId(), e.contextIdType())).toList());
    }

    @Override
    public void forgetCharacterMarket(long eveCharacterId) {
        for (var route : List.of("orders", "orders/history", "wallet/transactions", "wallet/journal")) {
            cache.forget("characters/%d/%s".formatted(eveCharacterId, route));
        }
    }

    @Override
    public EsiResult<List<CharacterNotification>> characterNotifications(long eveCharacterId) {
        return paged(CHARACTER_NOTIFICATION_GROUP, "/" + notifications(eveCharacterId), true, false, false,
                new ParameterizedTypeReference<List<EsiNotification>>() { },
                new Auth(eveCharacterId, NOTIFICATIONS_SCOPE))
                .map(all -> all.stream().map(n -> new CharacterNotification(n.notificationId(), n.type(), n.senderId(),
                        n.timestamp(), n.text() == null ? "" : n.text())).toList());
    }

    @Override
    public void forgetCharacterNotifications(long eveCharacterId) {
        cache.forget(notifications(eveCharacterId));
    }

    private static String notifications(long eveCharacterId) {
        return "characters/%d/notifications".formatted(eveCharacterId);
    }

    @Override
    public EsiResult<List<CharacterColony>> characterColonies(long eveCharacterId) {
        return paged(CHARACTER_INDUSTRY_GROUP, "/characters/%d/planets".formatted(eveCharacterId), true, false, false,
                new ParameterizedTypeReference<List<EsiColony>>() { },
                new Auth(eveCharacterId, PLANETS_SCOPE))
                .map(colonies -> colonies.stream().map(colony -> new CharacterColony(colony.solarSystemId(),
                        colony.planetId(), colony.planetType(), colony.upgradeLevel(), colony.numPins(),
                        colony.lastUpdate())).toList());
    }

    @Override
    public EsiResult<List<ColonyPin>> characterColony(long eveCharacterId, long planetId) {
        var uri = "/characters/%d/planets/%d".formatted(eveCharacterId, planetId);
        // Nothing about this route is stored: the cache's key would name the planet beside the character, where support can
        // read it. Its caller reads far less often than ESI's 10 minutes, so no call comes before Expires.
        var answer = getObject(CHARACTER_INDUSTRY_GROUP, uri, new Auth(eveCharacterId, PLANETS_SCOPE),
                EsiColonyLayout.class);
        if (answer.problem() != null) {
            // an unreachable ESI is reported with the whole address, which names the planet
            return EsiResult.failed(answer.problem().replaceAll("\\d{5,}", "{id}"));
        }
        if (answer.status() != 200 || answer.body() == null) {
            return EsiResult.failed("ESI answered " + answer.status() + " for a planetary colony");
        }
        return EsiResult.updated(answer.body().pins().stream().map(HttpEsiClient::toColonyPin).toList(),
                expiresOf(answer.headers()), lastModifiedOf(answer.headers()));
    }

    @Override
    public void forgetCharacterColonies(long eveCharacterId) {
        // only the list is stored
        cache.forget("characters/%d/planets".formatted(eveCharacterId));
    }

    private static ColonyPin toColonyPin(EsiPin pin) {
        var details = pin.extractor();
        var schematic = pin.schematicId() != null || pin.factory() == null ? pin.schematicId()
                : pin.factory().schematicId();
        return new ColonyPin(pin.pinId(), pin.typeId(), schematic, pin.lastCycleStart(), pin.installTime(),
                pin.expiryTime(), details == null ? null : new ColonyPin.Extractor(details.productTypeId(),
                        details.cycleTime(), details.qtyPerCycle(),
                        details.heads() == null ? List.of() : details.heads().stream()
                                .map(head -> new ColonyPin.Head(head.headId(), head.latitude(), head.longitude())).toList(),
                        details.headRadius()), pin.contents() == null ? List.of() : pin.contents().stream()
                        .map(content -> new ColonyPin.Content(content.typeId(), content.amount())).toList());
    }

    @Override
    public EsiResult<java.util.Map<Long, String>> publicNames(List<Long> ids) {
        if (ids.isEmpty()) {
            return EsiResult.updated(java.util.Map.of(), clock.instant());
        }
        var uri = "/universe/names";
        var wait = limiter.before(PUBLIC_DETAIL_GROUP);
        if (wait.isPresent()) {
            return EsiResult.failed(wait.get());
        }
        var json = ids.stream().distinct().map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(",", "[", "]"))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        simultaneous.acquireUninterruptibly();
        try {
            var answer = http.post().uri(uri)
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .contentLength(json.length)
                    .body(json)
                    .exchange((request, response) -> new Single<List<EsiPublicName>>(response.getStatusCode().value(),
                            response.getHeaders(),
                            response.getStatusCode().value() == 200
                                    ? response.bodyTo(new ParameterizedTypeReference<List<EsiPublicName>>() { }) : null,
                            null, response.getStatusCode().value() == 200 ? null : errorText(response)));
            limiter.record(PUBLIC_DETAIL_GROUP, uri, answer.status(), answer.headers());
            if (answer.status() != 200 || answer.body() == null) {
                return EsiResult.failed("ESI answered " + answer.status() + " for universe/names");
            }
            var names = new java.util.HashMap<Long, String>();
            answer.body().forEach(name -> names.put(name.id(), name.name()));
            return EsiResult.updated(java.util.Map.copyOf(names), expiresOf(answer.headers()));
        } catch (RestClientException e) {
            return EsiResult.failed("ESI could not be reached: " + e.getMessage());
        } finally {
            simultaneous.release();
        }
    }

    @Override
    public EsiResult<CharacterAffiliation> characterAffiliation(long eveCharacterId) {
        var uri = "/characters/affiliation";
        var wait = limiter.before(PUBLIC_DETAIL_GROUP);
        if (wait.isPresent()) {
            return EsiResult.failed(wait.get());
        }
        var json = ("[" + eveCharacterId + "]").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        simultaneous.acquireUninterruptibly();
        try {
            var answer = http.post().uri(uri)
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .contentLength(json.length)
                    .body(json)
                    .exchange((request, response) -> new Single<List<EsiAffiliation>>(response.getStatusCode().value(),
                            response.getHeaders(),
                            response.getStatusCode().value() == 200
                                    ? response.bodyTo(new ParameterizedTypeReference<List<EsiAffiliation>>() { }) : null,
                            null, response.getStatusCode().value() == 200 ? null : errorText(response)));
            limiter.record(PUBLIC_DETAIL_GROUP, uri, answer.status(), answer.headers());
            if (answer.status() != 200 || answer.body() == null || answer.body().isEmpty()
                    || answer.body().getFirst().corporationId() <= 0) {
                return EsiResult.failed("ESI answered " + answer.status() + " without an affiliation");
            }
            var found = answer.body().getFirst();
            return EsiResult.updated(new CharacterAffiliation(found.corporationId(), found.allianceId()),
                    expiresOf(answer.headers()));
        } catch (RestClientException e) {
            return EsiResult.failed("ESI could not be reached: " + e.getMessage());
        } finally {
            simultaneous.release();
        }
    }

    @Override
    public EsiResult<Long> characterCorporationId(long eveCharacterId) {
        var answer = object(PUBLIC_DETAIL_GROUP, "/characters/%d".formatted(eveCharacterId), null, EsiCharacter.class);
        if (answer.data() != null && answer.data().corporationId() <= 0) {
            // an answer without a corporation (an unexpected shape) must not become corporation 0
            return EsiResult.failed("ESI gave no corporation for character " + eveCharacterId);
        }
        return answer.map(character -> character.corporationId());
    }

    @Override
    public Optional<Instant> characterAssetsExpire(long eveCharacterId) {
        return cache.find("characters/%d/assets".formatted(eveCharacterId)).map(EsiCache.Entry::expires);
    }

    @Override
    public void forgetCharacter(long eveCharacterId) {
        // the trailing slash keeps characters/123/ from matching characters/1234/
        cache.forgetPrefix("characters/%d/".formatted(eveCharacterId));
    }

    @Override
    public void forgetCorporation(long eveCorporationId) {
        cache.forgetPrefix("corporations/%d/".formatted(eveCorporationId));
    }

    @Override
    public EsiResult<java.util.Set<String>> characterRoles(long eveCharacterId) {
        return object(CHARACTER_DETAIL_GROUP, "/characters/%d/roles".formatted(eveCharacterId),
                new Auth(eveCharacterId, ROLES_SCOPE), EsiRoles.class)
                .map(roles -> roles.roles() == null ? java.util.Set.<String>of() : java.util.Set.copyOf(roles.roles()));
    }

    @Override
    public EsiResult<String> corporationName(long eveCorporationId) {
        return object(PUBLIC_DETAIL_GROUP, "/corporations/%d".formatted(eveCorporationId), null, EsiCorporation.class)
                .map(corporation -> corporation.name());
    }

    @Override
    public EsiResult<List<CharacterAsset>> corporationAssets(long eveCorporationId, long viaEveCharacterId) {
        return paged(CORPORATION_ASSET_GROUP, "/corporations/%d/assets".formatted(eveCorporationId), true, false,
                new ParameterizedTypeReference<List<EsiAsset>>() { },
                new Auth(viaEveCharacterId, CORPORATION_ASSETS_SCOPE))
                .map(assets -> assets.stream().map(HttpEsiClient::toCharacterAsset).toList());
    }

    @Override
    public EsiResult<List<CharacterBlueprint>> corporationBlueprints(long eveCorporationId, long viaEveCharacterId) {
        return paged(CORPORATION_INDUSTRY_GROUP, "/corporations/%d/blueprints".formatted(eveCorporationId), true,
                false, new ParameterizedTypeReference<List<EsiBlueprint>>() { },
                new Auth(viaEveCharacterId, CORPORATION_BLUEPRINTS_SCOPE))
                .map(blueprints -> blueprints.stream().map(HttpEsiClient::toCharacterBlueprint).toList());
    }

    @Override
    public EsiResult<List<CorporationJob>> corporationJobs(long eveCorporationId, long viaEveCharacterId) {
        // without include_completed a job is gone once delivered, and a delivery after the asset data would be missed
        return paged(CORPORATION_INDUSTRY_GROUP,
                "/corporations/%d/industry/jobs?include_completed=true".formatted(eveCorporationId), true, false,
                new ParameterizedTypeReference<List<EsiJob>>() { },
                new Auth(viaEveCharacterId, CORPORATION_JOBS_SCOPE))
                .map(jobs -> jobs.stream().map(HttpEsiClient::toCorporationJob).toList());
    }

    @Override
    public void forgetCorporationJobs(long eveCorporationId) {
        cache.forgetPrefix("corporations/%d/industry/".formatted(eveCorporationId));
    }

    @Override
    public EsiResult<java.util.Map<Long, String>> characterAssetNames(long eveCharacterId, List<Long> itemIds) {
        return names(CHARACTER_ASSET_GROUP, "/characters/%d/assets/names".formatted(eveCharacterId),
                new Auth(eveCharacterId, ASSETS_SCOPE), itemIds);
    }

    @Override
    public EsiResult<java.util.Map<Long, String>> corporationAssetNames(long eveCorporationId, long viaEveCharacterId,
            List<Long> itemIds) {
        return names(CORPORATION_ASSET_GROUP, "/corporations/%d/assets/names".formatted(eveCorporationId),
                new Auth(viaEveCharacterId, CORPORATION_ASSETS_SCOPE), itemIds);
    }

    /** ESI takes at most this many item ids in one names call. */
    private static final int MOST_NAMES_PER_CALL = 1000;

    /**
     * Asks for the names in chunks of {@link #MOST_NAMES_PER_CALL}. One failed chunk fails the whole result, so the
     * caller never mistakes "some names" for "all names". ESI answers an item that has no name of its own with the word
     * "None", which is left out here as well as an empty one. Spaces are never trimmed.
     */
    private EsiResult<java.util.Map<Long, String>> names(String group, String uri, Auth auth, List<Long> itemIds) {
        var result = new java.util.LinkedHashMap<Long, String>();
        for (int from = 0; from < itemIds.size(); from += MOST_NAMES_PER_CALL) {
            var chunk = itemIds.subList(from, Math.min(from + MOST_NAMES_PER_CALL, itemIds.size()));
            var answer = postNames(group, uri, auth, chunk);
            if (answer.problem() != null) {
                return EsiResult.failed(answer.problem());
            }
            if (answer.status() != 200 || answer.body() == null) {
                if (answer.status() == 404) {
                    findRefusedNames(group, uri, auth, chunk, new int[] {MOST_PROBE_CALLS});
                }
                // ESI's own words say why, for example which ids it refused. They hold no token.
                return EsiResult.failed("ESI answered " + answer.status() + " for " + uri.replaceFirst("^/", "")
                        + (answer.error() == null ? "" : ": " + answer.error()));
            }
            for (var entry : answer.body()) {
                // a name is kept exactly as the player typed it: players put spaces first to control how the game
                // sorts their containers and ships, so only an empty name, or ESI's word for "no name", means unnamed
                if (entry.name() != null && !entry.name().isEmpty() && !"None".equals(entry.name())) {
                    result.put(entry.itemId(), entry.name());
                }
            }
        }
        return EsiResult.updated(result, clock.instant());
    }

    /** The most extra calls made to find the ids ESI refuses in one failed names call. */
    private static final int MOST_PROBE_CALLS = 30;

    /**
     * Diagnosis only, and it changes no result: ESI answers 404 "Invalid IDs in the request" without saying which ids,
     * so the failed ids are halved and asked again until the single refused ones are known, and those are logged. The
     * log line gives the facts the rule is built from (the item ids are the game's, not a person's).
     */
    private void findRefusedNames(String group, String uri, Auth auth, List<Long> ids, int[] callsLeft) {
        if (ids.size() == 1) {
            log.warn("ESI refused item {} in {}", ids.get(0), uri.replaceFirst("^/", "").replaceAll("\\d+", "{id}"));
            return;
        }
        var middle = ids.size() / 2;
        for (var half : List.of(ids.subList(0, middle), ids.subList(middle, ids.size()))) {
            if (callsLeft[0]-- <= 0) {
                log.warn("Stopped looking for the refused items after {} calls", MOST_PROBE_CALLS);
                return;
            }
            var answer = postNames(group, uri, auth, half);
            if (answer.status() == 404) {
                findRefusedNames(group, uri, auth, half, callsLeft);
            }
        }
    }

    private Single<List<EsiName>> postNames(String group, String uri, Auth auth, List<Long> ids) {
        var answer = postNamesOnce(group, uri, auth, ids);
        if (answer.status() == 401) {
            tokens.invalidate(auth.eveCharacterId());
            answer = postNamesOnce(group, uri, auth, ids);
        }
        return answer;
    }

    private Single<List<EsiName>> postNamesOnce(String group, String uri, Auth auth, List<Long> ids) {
        var wait = limiter.before(group);
        if (wait.isPresent()) {
            return Single.problem(wait.get());
        }
        var grant = tokens.accessToken(auth.eveCharacterId(), auth.scope());
        if (grant.problem() != null) {
            return Single.problem(why(grant, auth));
        }
        simultaneous.acquireUninterruptibly();
        try {
            // The body is written out here and sent with its length, not streamed in chunks: ESI answered some calls with
            // "too few items for 'item_ids'", as if the body had not arrived (seen 2026-11-10).
            var json = ids.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",", "[", "]"))
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            var answer = http.post().uri(uri)
                    .headers(headers -> headers.setBearerAuth(grant.token()))
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .contentLength(json.length)
                    .body(json)
                    .exchange((request, response) -> new Single<List<EsiName>>(response.getStatusCode().value(),
                            response.getHeaders(),
                            response.getStatusCode().value() == 200
                                    ? response.bodyTo(new ParameterizedTypeReference<List<EsiName>>() { }) : null,
                            null, response.getStatusCode().value() == 200 ? null : errorText(response)));
            limiter.record(group, uri, answer.status(), answer.headers());
            return answer;
        } catch (RestClientException e) {
            return Single.problem("ESI could not be reached: " + e.getMessage());
        } finally {
            simultaneous.release();
        }
    }

    @Override
    public EsiResult<java.util.Map<Integer, String>> corporationHangars(long eveCorporationId,
                                                                      long viaEveCharacterId) {
        return object(CORPORATION_DIVISIONS_GROUP, "/corporations/%d/divisions".formatted(eveCorporationId),
                new Auth(viaEveCharacterId, DIVISIONS_SCOPE), EsiDivisions.class)
                .map(divisions -> {
                    var names = new java.util.TreeMap<Integer, String>();
                    if (divisions.hangar() != null) {
                        divisions.hangar().stream().filter(h -> h.name() != null)
                                .forEach(h -> names.put(h.division(), h.name()));
                    }
                    return (java.util.Map<Integer, String>) names;
                });
    }

    /**
     * One object route, not cached here: the caller keeps the answer and asks again after a while (see esi.md). A
     * missing token or a status other than 200 is a failure with a reason that holds no token.
     */
    private <T> EsiResult<T> object(String group, String uri, Auth auth, Class<T> type) {
        var answer = getObject(group, uri, auth, type);
        if (answer.problem() != null) {
            return EsiResult.failed(answer.problem());
        }
        if (answer.status() != 200 || answer.body() == null) {
            return EsiResult.failed("ESI answered " + answer.status() + " for " + uri.replaceFirst("^/", ""));
        }
        return EsiResult.updated(answer.body(), expiresOf(answer.headers()));
    }

    @Override
    public StructureLookup structure(long eveCharacterId, long structureId) {
        var auth = new Auth(eveCharacterId, STRUCTURES_SCOPE);
        var uri = "/universe/structures/%d".formatted(structureId);
        var answer = getObject(STRUCTURE_GROUP, uri, auth, EsiStructure.class);
        if (answer.problem() != null) {
            return StructureLookup.failed(answer.problem());
        }
        return switch (answer.status()) {
            case 200 -> answer.body() == null || answer.body().name() == null
                    ? StructureLookup.failed("ESI answered without a name for structure " + structureId)
                    : StructureLookup.found(answer.body().name(), answer.body().solarSystemId());
            case 403 -> StructureLookup.noAccess(answer.error());
            case 404 -> StructureLookup.notFound(answer.error());
            default -> StructureLookup.failed("ESI answered " + answer.status() + " for structure " + structureId);
        };
    }

    /** One object route, asked with a token, and once more after a 401. */
    private <T> Single<T> getObject(String group, String uri, Auth auth, Class<T> type) {
        var answer = getObjectOnce(group, uri, auth, type);
        if (answer.status() == 401 && auth != null) {
            tokens.invalidate(auth.eveCharacterId());
            answer = getObjectOnce(group, uri, auth, type);
        }
        return answer;
    }

    /** With no {@code auth} the route is public and is asked without a token. */
    private <T> Single<T> getObjectOnce(String group, String uri, Auth auth, Class<T> type) {
        var wait = limiter.before(group);
        if (wait.isPresent()) {
            return Single.problem(wait.get());
        }
        String bearer = null;
        if (auth != null) {
            var grant = tokens.accessToken(auth.eveCharacterId(), auth.scope());
            if (grant.problem() != null) {
                return Single.problem(why(grant, auth));
            }
            bearer = grant.token();
        }
        var bearerToken = bearer;
        simultaneous.acquireUninterruptibly();
        try {
            var answer = http.get().uri(uri)
                    .headers(headers -> {
                        if (bearerToken != null) {
                            headers.setBearerAuth(bearerToken);
                        }
                    })
                    .exchange((request, response) -> new Single<T>(response.getStatusCode().value(),
                            response.getHeaders(),
                            response.getStatusCode().value() == 200 ? response.bodyTo(type) : null,
                            null, response.getStatusCode().value() == 200 ? null : errorText(response)));
            limiter.record(group, uri, answer.status(), answer.headers());
            return answer;
        } catch (RestClientException e) {
            return Single.problem("ESI could not be reached: " + e.getMessage());
        } finally {
            simultaneous.release();
        }
    }

    private static String why(TokenGrant grant, Auth auth) {
        return switch (grant.problem()) {
            case NEEDS_REAUTHORIZATION -> "The character needs to be authorized again";
            case MISSING_SCOPE -> "The character did not grant " + auth.scope();
            case UNAVAILABLE -> "A token for the character is not available right now";
        };
    }

    /** Which character's token a call is made with, and the scope that call needs. */
    private record Auth(long eveCharacterId, String scope) {
    }

    /** A page of the whole order book that came from another copy than the first page, with what ESI sent with it. */
    private record ChangedPage(int number, HttpHeaders headers) {
    }

    /**
     * Reads a route through all its pages. With {@code cached}, the route is not asked again before {@code Expires}
     * and is asked with {@code If-None-Match} afterwards. A 204 gives an updated, empty list. With {@code goneOn403},
     * so does a 403: for a public contract's lines, ESI's OpenAPI spec says 204 for a contract that has expired or been
     * accepted, but ESI answers 403 "Contract accepted by player, requires authorization" for one accepted after the
     * list was cached (seen 2026-11-09).
     */
    private <E> EsiResult<List<E>> paged(String group, String path, boolean cached, boolean goneOn403,
                                         ParameterizedTypeReference<List<E>> type) {
        return paged(group, path, cached, goneOn403, type, null);
    }

    private <E> EsiResult<List<E>> paged(String group, String path, boolean cached, boolean goneOn403,
                                         ParameterizedTypeReference<List<E>> type, Auth auth) {
        return paged(group, path, cached, goneOn403, true, type, auth);
    }

    /** With {@code paginated} false the route has no pages, and its one answer is read as it is. */
    private <E> EsiResult<List<E>> paged(String group, String path, boolean cached, boolean goneOn403, boolean paginated,
                                         ParameterizedTypeReference<List<E>> type, Auth auth) {
        var key = path.substring(1);
        var stored = cached ? cache.find(key) : Optional.<EsiCache.Entry>empty();
        if (stored.isPresent() && stored.get().expires().isAfter(clock.instant())) {
            return EsiResult.unchanged(stored.get().expires(), stored.get().lastModified());
        }
        var separator = path.contains("?") ? "&" : "?";
        // A page set that changes while it is read is read again once, without asking for a 304
        for (int attempt = 0; attempt < 2; attempt++) {
            var etag = attempt == 0 ? stored.map(EsiCache.Entry::etag).orElse(null) : null;
            var first = get(group, paginated ? path + separator + "page=1" : path, etag, type, auth);
            if (first.problem() != null) {
                return EsiResult.failed(first.problem());
            }
            if (first.status() == 304 && stored.isPresent()) {
                return this.<List<E>>stillCurrent(key, stored.get(), first.headers())
                        .withErrorsLeft(errorsLeft(first.headers()));
            }
            if (first.status() == 204 || (goneOn403 && first.status() == 403)) {
                return EsiResult.updated(List.<E>of(), expiresOf(first.headers()), lastModifiedOf(first.headers()));
            }
            if (first.status() != 200) {
                return EsiResult.<List<E>>failed("ESI answered " + first.status() + " for " + key)
                        .withErrorsLeft(errorsLeft(first.headers()));
            }
            var rows = new ArrayList<>(first.body());
            var lastModified = first.headers().getLastModified();
            var pages = (int) number(first.headers().getFirst("X-Pages"), 1);
            var consistent = true;
            for (int page = 2; page <= pages && consistent; page++) {
                var next = get(group, path + separator + "page=" + page, null, type, auth);
                if (next.problem() != null) {
                    return EsiResult.failed(next.problem());
                }
                if (next.status() != 200) {
                    return EsiResult.failed("ESI answered " + next.status() + " for page " + page + " of " + key);
                }
                consistent = next.headers().getLastModified() == lastModified;
                rows.addAll(next.body());
            }
            if (consistent) {
                var expires = expiresOf(first.headers());
                if (cached) {
                    cache.save(key, new EsiCache.Entry(first.headers().getETag(),
                            lastModified < 0 ? null : Instant.ofEpochMilli(lastModified), expires), clock.instant());
                }
                return EsiResult.<List<E>>updated(rows, expires, lastModified < 0 ? null : Instant.ofEpochMilli(lastModified))
                        .withErrorsLeft(errorsLeft(first.headers()));
            }
        }
        return EsiResult.failed("The pages of " + key + " changed while they were being read");
    }

    private <E> Page<E> get(String group, String uri, String etag, ParameterizedTypeReference<List<E>> type,
                            Auth auth) {
        var page = getOnce(group, uri, etag, type, auth);
        if (page.status() == 401 && auth != null) {
            // The token was refused: forget it and ask once more with a fresh one. Never a loop.
            tokens.invalidate(auth.eveCharacterId());
            page = getOnce(group, uri, etag, type, auth);
        }
        return page;
    }

    private <E> Page<E> getOnce(String group, String uri, String etag, ParameterizedTypeReference<List<E>> type,
                                Auth auth) {
        var wait = limiter.before(group);
        if (wait.isPresent()) {
            return Page.problem(wait.get());
        }
        String bearer = null;
        if (auth != null) {
            var grant = tokens.accessToken(auth.eveCharacterId(), auth.scope());
            if (grant.problem() != null) {
                return Page.problem(why(grant, auth));
            }
            bearer = grant.token();
        }
        var bearerToken = bearer;
        simultaneous.acquireUninterruptibly();
        try {
            var page = http.get().uri(uri)
                    .headers(headers -> {
                        if (etag != null) {
                            headers.set(HttpHeaders.IF_NONE_MATCH, etag);
                        }
                        if (bearerToken != null) {
                            headers.setBearerAuth(bearerToken);
                        }
                    })
                    .exchange((request, response) -> new Page<E>(response.getStatusCode().value(),
                            response.getHeaders(), bodyOf(response, type), null));
            limiter.record(group, uri, page.status(), page.headers());
            return page;
        } catch (RestClientException e) {
            return Page.problem("ESI could not be reached: " + e.getMessage());
        } finally {
            simultaneous.release();
        }
    }

    /**
     * The rows of a 200, or null for any other status. A 200 with no body at all is an empty list: ESI answers that
     * for some public contracts that are still in the region's list (seen 2026-11-09, content-length 0), and Spring
     * then reads the body as null.
     */
    private static <E> List<E> bodyOf(RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse response,
                                      ParameterizedTypeReference<List<E>> type) throws java.io.IOException {
        if (response.getStatusCode().value() != 200) {
            return null;
        }
        var body = response.bodyTo(type);
        return body == null ? List.of() : body;
    }

    private static Instant lastModifiedOf(HttpHeaders headers) {
        var modified = headers.getLastModified();
        return modified < 0 ? null : Instant.ofEpochMilli(modified);
    }

    private Instant expiresOf(HttpHeaders headers) {
        var expires = headers.getExpires();
        if (expires > 0) {
            return Instant.ofEpochMilli(expires);
        }
        var cacheControl = headers.getCacheControl();
        if (cacheControl != null) {
            var matcher = MAX_AGE.matcher(cacheControl);
            if (matcher.find()) {
                return clock.instant().plusSeconds(Long.parseLong(matcher.group(1)));
            }
        }
        return clock.instant().plus(FALLBACK_CACHE_TIME);
    }

    private static long number(String text, long fallback) {
        try {
            return Long.parseLong(text.trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static String userAgent(EsiProperties properties) {
        var version = HttpEsiClient.class.getPackage().getImplementationVersion();
        var contact = properties.contactEmail().isBlank() ? "" : properties.contactEmail() + "; ";
        return "EveAssist/%s (%s+https://github.com/tvogel8570/EveAssist)".formatted(version == null ? "dev" : version, contact);
    }

    private static MarketPrice toMarketPrice(EsiMarketPrice price) {
        return new MarketPrice(price.typeId(), price.adjustedPrice(), price.averagePrice());
    }

    private static MarketOrder toMarketOrder(EsiOrder order) {
        return new MarketOrder(order.orderId(), order.typeId(), order.locationId(), order.buy(), order.price(),
                order.volumeRemain(), order.issued());
    }

    private static CharacterMarketOrder toOwnOrder(EsiOwnOrder order) {
        return new CharacterMarketOrder(order.orderId(), order.typeId(), order.locationId(), order.regionId(),
                Boolean.TRUE.equals(order.buy()), order.range(), order.price(), order.volumeRemain(), order.volumeTotal(),
                order.minVolume(), order.escrow(), order.duration(), order.issued(), order.corporation(), order.state());
    }

    private static WalletTransaction toTransaction(EsiTransaction t) {
        return new WalletTransaction(t.transactionId(), t.date(), t.typeId(), t.locationId(), t.quantity(), t.unitPrice(),
                t.buy(), t.personal(), t.journalRefId());
    }

    private static CharacterAsset toCharacterAsset(EsiAsset asset) {
        return new CharacterAsset(asset.itemId(), asset.typeId(), asset.quantity(), asset.locationId(),
                asset.locationType(), asset.locationFlag(), asset.singleton(), asset.blueprintCopy());
    }

    private static CharacterBlueprint toCharacterBlueprint(EsiBlueprint blueprint) {
        return new CharacterBlueprint(blueprint.itemId(), blueprint.typeId(), blueprint.locationId(),
                blueprint.locationFlag(), blueprint.quantity(), blueprint.materialEfficiency(),
                blueprint.timeEfficiency(), blueprint.runs() == null ? -1 : blueprint.runs());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiAsset(
            @JsonProperty("item_id") long itemId,
            @JsonProperty("type_id") int typeId,
            @JsonProperty("quantity") long quantity,
            @JsonProperty("location_id") long locationId,
            @JsonProperty("location_type") String locationType,
            @JsonProperty("location_flag") String locationFlag,
            @JsonProperty("is_singleton") boolean singleton,
            @JsonProperty("is_blueprint_copy") Boolean blueprintCopy) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiBlueprint(
            @JsonProperty("item_id") long itemId,
            @JsonProperty("type_id") int typeId,
            @JsonProperty("location_id") long locationId,
            @JsonProperty("location_flag") String locationFlag,
            @JsonProperty("quantity") long quantity,
            @JsonProperty("material_efficiency") int materialEfficiency,
            @JsonProperty("time_efficiency") int timeEfficiency,
            @JsonProperty("runs") Integer runs) {
    }

    private static CorporationJob toCorporationJob(EsiJob job) {
        return new CorporationJob(job.jobId(), job.installerId(), job.facilityId(), job.locationId(), job.activityId(),
                job.blueprintId(), job.blueprintTypeId(), job.blueprintLocationId(), job.outputLocationId(),
                job.productTypeId(), job.runs(), job.successfulRuns(), job.status(), job.startDate(), job.endDate(),
                job.completedDate());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiJob(
            @JsonProperty("job_id") long jobId,
            @JsonProperty("installer_id") long installerId,
            @JsonProperty("facility_id") long facilityId,
            @JsonProperty("location_id") long locationId,
            @JsonProperty("activity_id") int activityId,
            @JsonProperty("blueprint_id") long blueprintId,
            @JsonProperty("blueprint_type_id") int blueprintTypeId,
            @JsonProperty("blueprint_location_id") long blueprintLocationId,
            @JsonProperty("output_location_id") long outputLocationId,
            @JsonProperty("product_type_id") Integer productTypeId,
            @JsonProperty("runs") int runs,
            @JsonProperty("successful_runs") Integer successfulRuns,
            @JsonProperty("status") String status,
            @JsonProperty("start_date") Instant startDate,
            @JsonProperty("end_date") Instant endDate,
            @JsonProperty("completed_date") Instant completedDate) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiColony(
            @JsonProperty("solar_system_id") int solarSystemId,
            @JsonProperty("planet_id") long planetId,
            @JsonProperty("planet_type") String planetType,
            @JsonProperty("upgrade_level") int upgradeLevel,
            @JsonProperty("num_pins") int numPins,
            @JsonProperty("last_update") Instant lastUpdate) {
    }

    /** Links and routes are not read: nothing uses them. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiColonyLayout(@JsonProperty("pins") List<EsiPin> pins) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiPin(
            @JsonProperty("pin_id") long pinId,
            @JsonProperty("type_id") int typeId,
            @JsonProperty("schematic_id") Integer schematicId,
            @JsonProperty("factory_details") EsiFactory factory,
            @JsonProperty("last_cycle_start") Instant lastCycleStart,
            @JsonProperty("install_time") Instant installTime,
            @JsonProperty("expiry_time") Instant expiryTime,
            @JsonProperty("extractor_details") EsiExtractor extractor,
            @JsonProperty("contents") List<EsiContent> contents) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiContent(@JsonProperty("type_id") int typeId, @JsonProperty("amount") long amount) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiFactory(@JsonProperty("schematic_id") Integer schematicId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiExtractor(
            @JsonProperty("product_type_id") Integer productTypeId,
            @JsonProperty("cycle_time") Integer cycleTime,
            @JsonProperty("qty_per_cycle") Integer qtyPerCycle,
            @JsonProperty("head_radius") Double headRadius,
            @JsonProperty("heads") List<EsiHead> heads) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiHead(
            @JsonProperty("head_id") int headId,
            @JsonProperty("latitude") double latitude,
            @JsonProperty("longitude") double longitude) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiNotification(
            @JsonProperty("notification_id") long notificationId,
            @JsonProperty("type") String type,
            @JsonProperty("sender_id") long senderId,
            @JsonProperty("timestamp") Instant timestamp,
            @JsonProperty("text") String text) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiPublicName(@JsonProperty("id") long id, @JsonProperty("name") String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiStructure(
            @JsonProperty("name") String name,
            @JsonProperty("solar_system_id") int solarSystemId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiMarketPrice(
            @JsonProperty("type_id") int typeId, @JsonProperty("adjusted_price") java.math.BigDecimal adjustedPrice,
            @JsonProperty("average_price") java.math.BigDecimal averagePrice) {
    }

    private record EsiName(@JsonProperty("item_id") long itemId, @JsonProperty("name") String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiCharacter(@JsonProperty("corporation_id") long corporationId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiCorporation(@JsonProperty("name") String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiRoles(@JsonProperty("roles") List<String> roles) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiDivisions(@JsonProperty("hangar") List<EsiHangar> hangar) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiHangar(@JsonProperty("division") int division, @JsonProperty("name") String name) {
    }

    private record Single<T>(int status, HttpHeaders headers, T body, String problem, String error) {
        static <T> Single<T> problem(String problem) {
            return new Single<>(0, null, null, problem, null);
        }
    }

    /** ESI's own words for an error, such as {"error":"Forbidden"}, cut short. It holds no token. */
    private static String errorText(org.springframework.http.client.ClientHttpResponse response) {
        try {
            var text = new String(response.getBody().readNBytes(300), java.nio.charset.StandardCharsets.UTF_8).trim();
            return text.isEmpty() ? null : text;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private record Page<E>(int status, HttpHeaders headers, List<E> body, String problem) {
        static <E> Page<E> problem(String problem) {
            return new Page<>(0, null, null, problem);
        }
    }

    private static PublicContract toPublicContract(EsiContract contract) {
        return new PublicContract(contract.contractId(), contract.type(),
                contract.price() == null ? BigDecimal.ZERO : contract.price(), contract.issuerId(),
                contract.dateIssued(), contract.dateExpired(), contract.startLocationId(),
                contract.volume() == null ? 0 : contract.volume());
    }

    private static PublicContractItem toPublicContractItem(EsiContractItem item) {
        return new PublicContractItem(item.recordId(), item.typeId(), item.quantity(), item.included(),
                Boolean.TRUE.equals(item.blueprintCopy()), item.materialEfficiency(), item.timeEfficiency(), item.runs());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record EsiHistoryDay(LocalDate date, BigDecimal average, BigDecimal highest, BigDecimal lowest, long volume,
                         @JsonProperty("order_count") long orderCount) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiOrder(
            @JsonProperty("order_id") long orderId,
            @JsonProperty("type_id") int typeId,
            @JsonProperty("location_id") long locationId,
            @JsonProperty("is_buy_order") boolean buy,
            @JsonProperty("price") BigDecimal price,
            @JsonProperty("volume_remain") long volumeRemain,
            @JsonProperty("issued") Instant issued) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiOwnOrder(
            @JsonProperty("order_id") long orderId,
            @JsonProperty("type_id") int typeId,
            @JsonProperty("location_id") long locationId,
            @JsonProperty("region_id") int regionId,
            @JsonProperty("is_buy_order") Boolean buy,
            @JsonProperty("range") String range,
            @JsonProperty("price") BigDecimal price,
            @JsonProperty("volume_remain") long volumeRemain,
            @JsonProperty("volume_total") long volumeTotal,
            @JsonProperty("min_volume") Long minVolume,
            @JsonProperty("escrow") BigDecimal escrow,
            @JsonProperty("duration") int duration,
            @JsonProperty("issued") Instant issued,
            @JsonProperty("is_corporation") boolean corporation,
            @JsonProperty("state") String state) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiTransaction(
            @JsonProperty("transaction_id") long transactionId,
            @JsonProperty("date") Instant date,
            @JsonProperty("type_id") int typeId,
            @JsonProperty("location_id") long locationId,
            @JsonProperty("quantity") long quantity,
            @JsonProperty("unit_price") BigDecimal unitPrice,
            @JsonProperty("is_buy") boolean buy,
            @JsonProperty("is_personal") boolean personal,
            @JsonProperty("journal_ref_id") long journalRefId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiJournalEntry(
            @JsonProperty("id") long id,
            @JsonProperty("date") Instant date,
            @JsonProperty("ref_type") String refType,
            @JsonProperty("amount") BigDecimal amount,
            @JsonProperty("tax") BigDecimal tax,
            @JsonProperty("context_id") Long contextId,
            @JsonProperty("context_id_type") String contextIdType) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiContract(
            @JsonProperty("contract_id") long contractId,
            @JsonProperty("type") String type,
            @JsonProperty("price") BigDecimal price,
            @JsonProperty("issuer_id") long issuerId,
            @JsonProperty("date_issued") Instant dateIssued,
            @JsonProperty("date_expired") Instant dateExpired,
            @JsonProperty("start_location_id") Long startLocationId,
            @JsonProperty("volume") Double volume) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record EsiContractItem(
            @JsonProperty("record_id") long recordId,
            @JsonProperty("type_id") int typeId,
            @JsonProperty("quantity") long quantity,
            @JsonProperty("is_included") boolean included,
            @JsonProperty("is_blueprint_copy") Boolean blueprintCopy,
            @JsonProperty("material_efficiency") Integer materialEfficiency,
            @JsonProperty("time_efficiency") Integer timeEfficiency,
            @JsonProperty("runs") Integer runs) {
    }
}
