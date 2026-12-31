package com.eveassist.market;

import com.eveassist.esi.CharacterAsset;
import com.eveassist.esi.CharacterBlueprint;
import com.eveassist.esi.EsiClient;
import com.eveassist.esi.EsiResult;
import com.eveassist.esi.MarketOrder;
import com.eveassist.esi.MarketPrice;
import com.eveassist.esi.PublicContract;
import com.eveassist.esi.PublicContractItem;
import com.eveassist.esi.StructureLookup;
import java.util.List;

/** An ESI that answers market orders only, so a test can write it as a lambda. */
@FunctionalInterface
interface OrdersEsi extends EsiClient {

    @Override
    default EsiResult<List<MarketPrice>> marketPrices() {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<List<MarketOrder>> regionMarketOrders(
            int regionId, java.util.function.Predicate<MarketOrder> keep, int atOnce, java.util.function.BooleanSupplier stop) {
        throw new UnsupportedOperationException();
    }

    @Override
    default void forgetRegionMarketOrders(int regionId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<List<com.eveassist.esi.MarketHistoryDay>> marketHistory(int regionId, int typeId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default void forgetMarketHistory(int regionId, int typeId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default void forgetMarketPrices() {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<List<PublicContract>> publicContracts(int regionId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<List<PublicContractItem>> publicContractItems(long contractId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<List<CharacterAsset>> characterAssets(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default java.util.Optional<java.time.Instant> characterAssetsExpire(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    default EsiResult<java.util.List<com.eveassist.esi.CharacterMarketOrder>> characterOrders(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    default EsiResult<java.util.List<com.eveassist.esi.CharacterMarketOrder>> characterOrderHistory(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    default EsiResult<java.util.List<com.eveassist.esi.WalletTransaction>> characterTransactions(long eveCharacterId, long newestStored) {
        throw new UnsupportedOperationException();
    }

    default EsiResult<java.util.List<com.eveassist.esi.WalletJournalEntry>> characterJournal(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    default void forgetCharacterMarket(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<List<CharacterBlueprint>> characterBlueprints(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default void forgetCharacter(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default void forgetCorporation(long eveCorporationId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default StructureLookup structure(long eveCharacterId, long structureId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<Long> characterCorporationId(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<java.util.Set<String>> characterRoles(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<String> corporationName(long eveCorporationId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<List<CharacterAsset>> corporationAssets(long eveCorporationId, long viaEveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<List<CharacterBlueprint>> corporationBlueprints(long eveCorporationId, long viaEveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<java.util.Map<Long, String>> characterAssetNames(long eveCharacterId, List<Long> itemIds) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<java.util.Map<Long, String>> corporationAssetNames(long eveCorporationId,
            long viaEveCharacterId, List<Long> itemIds) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<java.util.Map<Integer, String>> corporationHangars(long eveCorporationId,
            long viaEveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<java.util.List<com.eveassist.esi.CharacterNotification>> characterNotifications(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<com.eveassist.esi.CharacterAffiliation> characterAffiliation(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<java.util.List<com.eveassist.esi.CharacterColony>> characterColonies(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<java.util.List<com.eveassist.esi.ColonyPin>> characterColony(long eveCharacterId, long planetId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default void forgetCharacterColonies(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default void forgetCharacterNotifications(long eveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<java.util.Map<Long, String>> publicNames(java.util.List<Long> ids) {
        throw new UnsupportedOperationException();
    }

    @Override
    default EsiResult<List<com.eveassist.esi.CorporationJob>> corporationJobs(long eveCorporationId, long viaEveCharacterId) {
        throw new UnsupportedOperationException();
    }

    @Override
    default void forgetCorporationJobs(long eveCorporationId) {
        throw new UnsupportedOperationException();
    }
}
