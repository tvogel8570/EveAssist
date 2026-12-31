package com.eveassist.esi;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Every call to ESI goes through here, so that caching, rate limits and the error limit are kept in one place.
 * Feature modules ask for a resource and never build ESI requests themselves.
 */
public interface EsiClient {

    /**
     * The orders for one item in a region, from {@code GET /markets/{region_id}/orders?type_id=...}. When the stored
     * copy is still valid, or ESI answers 304, the result is {@link EsiResult.Outcome#UNCHANGED} and the caller keeps
     * what it stored.
     */
    EsiResult<List<MarketOrder>> marketOrders(int regionId, int typeId);

    /**
     * The orders in a region that {@code keep} accepts, from the whole of {@code GET /markets/{region_id}/orders}. That
     * is hundreds of pages of one copy, which ESI replaces every few minutes, so {@code atOnce} pages are read at a time,
     * and only the accepted orders are held. When the pages are not all of one copy the result is
     * {@link EsiResult.Outcome#FAILED} and its {@code expires} says when the newer copy ends, so that the caller can read
     * that one instead. Every other failure has no {@code expires}. Once {@code stop} says so, no more pages are asked
     * for and the result is a failure. The other outcomes are those of {@link #marketOrders}.
     */
    EsiResult<List<MarketOrder>> regionMarketOrders(int regionId, Predicate<MarketOrder> keep, int atOnce, BooleanSupplier stop);

    /**
     * Forgets the stored {@code ETag} and expiry of a region's whole order book, so that the next call reads all of it.
     * For a caller that holds nothing of it. What is stored about single items stays.
     */
    void forgetRegionMarketOrders(int regionId);

    /**
     * An item's daily trade in a region, from {@code GET /markets/{region_id}/history?type_id=...}, as far back as ESI
     * keeps it. An item that never traded has no days. The outcomes are those of {@link #marketOrders}.
     */
    EsiResult<List<MarketHistoryDay>> marketHistory(int regionId, int typeId);

    /**
     * Forgets the stored {@code ETag} and expiry of one item's history, so that the next call reads all of it. For a
     * caller that needs the days themselves, or could not keep them.
     */
    void forgetMarketHistory(int regionId, int typeId);

    /**
     * CCP's adjusted and average price of every item type, from {@code GET /markets/prices}. Public, not paginated, and cached by ESI
     * for an hour, so a call before that is answered from the client's own copy. The outcomes are those of {@link #marketOrders}.
     */
    EsiResult<List<MarketPrice>> marketPrices();

    /**
     * Forgets the stored {@code ETag} and expiry of {@code /markets/prices}, so that the next call asks for the whole answer. For a
     * caller that finds ESI saying "unchanged" while it holds nothing, which would otherwise repeat for as long as ESI's copy lasts.
     */
    void forgetMarketPrices();

    /**
     * All public contracts in a region, from {@code GET /contracts/public/{region_id}}, read through every page. The
     * outcomes are those of {@link #marketOrders}.
     */
    EsiResult<List<PublicContract>> publicContracts(int regionId);

    /**
     * The lines of one public contract, from {@code GET /contracts/public/items/{contract_id}}. A contract's items do
     * not change, so the client does not cache this route: the caller asks once and keeps the answer. The result is
     * {@link EsiResult.Outcome#UPDATED} with no lines when ESI answers 204, which means the contract has expired or
     * was accepted.
     */
    EsiResult<List<PublicContractItem>> publicContractItems(long contractId);

    /**
     * Everything a character owns, from {@code GET /characters/{character_id}/assets}, read through every page. It
     * needs the scope {@value #ASSETS_SCOPE}, and is asked with the character's access token (see {@link AccessTokens}).
     * The outcomes are those of {@link #marketOrders}. A character that needs re-authorization or lacks the scope is a
     * {@link EsiResult.Outcome#FAILED} result whose problem says so, and ESI is not called.
     */
    EsiResult<List<CharacterAsset>> characterAssets(long eveCharacterId);

    String ASSETS_SCOPE = "esi-assets.read_assets.v1";

    /**
     * When ESI's copy of a character's assets changes next, as the last answer for it said. It asks ESI nothing. Empty when
     * no answer is stored, such as for a character never fetched or one just forgotten. A time already past means the next
     * {@link #characterAssets} call asks ESI.
     */
    java.util.Optional<java.time.Instant> characterAssetsExpire(long eveCharacterId);

    /** Everything a character owns in blueprint form, from {@code GET /characters/{character_id}/blueprints}. */
    EsiResult<List<CharacterBlueprint>> characterBlueprints(long eveCharacterId);

    String CHARACTER_BLUEPRINTS_SCOPE = "esi-characters.read_blueprints.v1";

    /** A character's open market orders, from {@code GET /characters/{character_id}/orders}. */
    EsiResult<List<CharacterMarketOrder>> characterOrders(long eveCharacterId);

    /** A character's cancelled and expired orders of the last 90 days, from {@code .../orders/history}, every page. */
    EsiResult<List<CharacterMarketOrder>> characterOrderHistory(long eveCharacterId);

    String CHARACTER_ORDERS_SCOPE = "esi-markets.read_character_orders.v1";

    /**
     * A character's wallet transactions, from {@code .../wallet/transactions}. The newest ones are read first, and older
     * ones are asked for with {@code from_id} until they reach {@code newestStored} or ESI has no more.
     *
     * @param newestStored the highest transaction id the caller already has, or 0
     */
    EsiResult<List<WalletTransaction>> characterTransactions(long eveCharacterId, long newestStored);

    /** A character's wallet journal of the last 30 days, from {@code .../wallet/journal}, every page. */
    EsiResult<List<WalletJournalEntry>> characterJournal(long eveCharacterId);

    String CHARACTER_WALLET_SCOPE = "esi-wallet.read_character_wallet.v1";

    /** Forgets what the client remembers of a character's orders and wallet, so that the next read is in full. */
    void forgetCharacterMarket(long eveCharacterId);

    /**
     * A character's newest notifications (at most 500), from {@code GET /characters/{character_id}/notifications}, asked
     * with the character's token. It needs the scope {@value #NOTIFICATIONS_SCOPE}. ESI has no way to ask for only the
     * newer ones. The outcomes are those of {@link #characterAssets}, and a result without a problem says in its
     * {@code expires} when ESI will have a newer answer.
     */
    EsiResult<List<CharacterNotification>> characterNotifications(long eveCharacterId);

    String NOTIFICATIONS_SCOPE = "esi-characters.read_notifications.v1";

    /**
     * A character's planetary colonies, from {@code GET /characters/{character_id}/planets}, asked with the character's
     * token. It needs the scope {@value #PLANETS_SCOPE}.
     */
    EsiResult<List<CharacterColony>> characterColonies(long eveCharacterId);

    /**
     * The buildings of one colony, from {@code GET /characters/{character_id}/planets/{planet_id}}. ESI gives a colony as
     * it was at its owner's last change to it. Every call asks ESI and nothing about it is stored, so call it no more often
     * than every 10 minutes. A problem never names the planet.
     */
    EsiResult<List<ColonyPin>> characterColony(long eveCharacterId, long planetId);

    /** Forgets the stored answer of a character's colony list, so that the next call reads all of it. */
    void forgetCharacterColonies(long eveCharacterId);

    String PLANETS_SCOPE = "esi-planets.manage_planets.v1";

    /**
     * Forgets the stored {@code ETag} and expiry of a character's notifications, so that the next call reads all of
     * them. For a caller that could not keep what it was given: it would otherwise be told "unchanged" and lose them.
     */
    void forgetCharacterNotifications(long eveCharacterId);

    /**
     * The names of characters, corporations and alliances (and other things with a public name), by id, from the public
     * {@code POST /universe/names}. An id ESI does not know fails the whole call. Not cached here.
     */
    EsiResult<java.util.Map<Long, String>> publicNames(List<Long> ids);

    /**
     * Forgets what is stored about a character's routes (the {@code ETag} and expiry of each), so that the next call asks
     * ESI for the whole answer instead of "unchanged since". A character that is removed must not leave an {@code ETag}
     * behind: linked again, ESI would answer 304 for assets that were deleted here, and the caller would be told
     * "unchanged" while holding nothing. Also used by a caller that finds exactly that. Does nothing for a character
     * nothing is stored for.
     */
    void forgetCharacter(long eveCharacterId);

    /** The same for a corporation's routes. */
    void forgetCorporation(long eveCorporationId);

    /**
     * The name of a player structure, from {@code GET /universe/structures/{structure_id}}, asked with the
     * character's token. It needs the scope {@value #STRUCTURES_SCOPE}. ESI answers only for a character that may dock
     * there, and answers 403 to the rest, which counts toward its error limit, so callers ask about as few structures
     * as they can. The answer is not cached here: the caller keeps it, as it keeps its other stored data.
     */
    StructureLookup structure(long eveCharacterId, long structureId);

    String STRUCTURES_SCOPE = "esi-universe.read_structures.v1";

    /**
     * The id of the corporation a character belongs to, from the public {@code GET /characters/{character_id}}. It
     * needs no token. The answer is not cached here: the caller keeps it and asks again only after a while.
     */
    EsiResult<Long> characterCorporationId(long eveCharacterId);

    /**
     * A character's corporation and alliance, from the public {@code POST /characters/affiliation}. It needs no token.
     * ESI caches it for an hour. The answer is not cached here.
     */
    EsiResult<CharacterAffiliation> characterAffiliation(long eveCharacterId);

    /**
     * The in-game corporation roles of a character, from {@code GET /characters/{character_id}/roles}, asked with the
     * character's token. It needs the scope {@value #ROLES_SCOPE}. The answer is not cached here, as for
     * {@link #characterCorporationId}.
     */
    EsiResult<java.util.Set<String>> characterRoles(long eveCharacterId);

    String ROLES_SCOPE = "esi-characters.read_corporation_roles.v1";

    /** The name of a corporation, from the public {@code GET /corporations/{corporation_id}}. Not cached here. */
    EsiResult<String> corporationName(long eveCorporationId);

    /**
     * Everything a corporation owns, from {@code GET /corporations/{corporation_id}/assets}, read through every page,
     * asked with the token of a character that has the Director role there. It needs the scope
     * {@value #CORPORATION_ASSETS_SCOPE}. The items have the same fields as a character's, and the outcomes are those
     * of {@link #characterAssets}. ESI answers 403 when the character has lost the role, which is a
     * {@link EsiResult.Outcome#FAILED} result. The stored copy is kept per corporation, not per account.
     */
    EsiResult<List<CharacterAsset>> corporationAssets(long eveCorporationId, long viaEveCharacterId);

    String CORPORATION_ASSETS_SCOPE = "esi-assets.read_corporation_assets.v1";

    /** Everything a corporation owns in blueprint form, read with a Director's token. */
    EsiResult<List<CharacterBlueprint>> corporationBlueprints(long eveCorporationId, long viaEveCharacterId);

    String CORPORATION_BLUEPRINTS_SCOPE = "esi-corporations.read_blueprints.v1";

    /**
     * The industry jobs of the whole corporation, delivered ones of the last 90 days included, read with a Director's
     * token.
     */
    EsiResult<List<CorporationJob>> corporationJobs(long eveCorporationId, long viaEveCharacterId);

    String CORPORATION_JOBS_SCOPE = "esi-industry.read_corporation_jobs.v1";

    /**
     * Forgets the cached jobs answer only, so that the next read gives the whole list again. Jobs that matched nothing
     * were not stored, so an "unchanged" answer could never match them to a container linked since.
     */
    void forgetCorporationJobs(long eveCorporationId);

    /**
     * The names a corporation gave its seven hangar divisions, by division number (1 to 7), from
     * {@code GET /corporations/{corporation_id}/divisions}, asked with a Director's token. It needs the scope
     * {@value #DIVISIONS_SCOPE}. Not cached here.
     */
    EsiResult<java.util.Map<Integer, String>> corporationHangars(long eveCorporationId, long viaEveCharacterId);

    String DIVISIONS_SCOPE = "esi-corporations.read_divisions.v1";

    /**
     * The names players gave to some of a character's items (containers and ships), from
     * {@code POST /characters/{character_id}/assets/names}, in as many calls as the 1,000 ids each takes. It needs the
     * scope {@value #ASSETS_SCOPE}. The map holds only items that have a name: an item without one is left out. Not
     * cached here, because the caller asks after the assets and keeps the answer with them. A failed call is a
     * {@link EsiResult.Outcome#FAILED} result and the caller goes on without names.
     */
    EsiResult<java.util.Map<Long, String>> characterAssetNames(long eveCharacterId, List<Long> itemIds);

    /**
     * The same for a corporation's items, from {@code POST /corporations/{corporation_id}/assets/names}, asked with a
     * Director's token. It needs the scope {@value #CORPORATION_ASSETS_SCOPE}.
     */
    EsiResult<java.util.Map<Long, String>> corporationAssetNames(long eveCorporationId, long viaEveCharacterId,
            List<Long> itemIds);
}
