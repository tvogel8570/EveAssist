package com.eveassist.trading.internal;

import com.eveassist.esi.CharacterMarketOrder;
import com.eveassist.esi.WalletJournalEntry;
import com.eveassist.esi.WalletTransaction;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores what ESI says of a character's orders and wallet. Rows are added and updated, never dropped: they go with the
 * character. A caller that reads for a user passes only the ids of the viewer's own characters.
 */
@Repository
public class CharacterOrderRepository {

    public record FetchState(UUID characterId, Kind kind, Instant fetchedAt, Instant changedAt, String problem) {
    }

    public record OpenOrder(UUID characterId, long orderId, int typeId, String typeName, long locationId, String station,
            boolean buy, BigDecimal price, long volumeRemain, long volumeTotal, Instant expires) {
    }

    public record Gap(UUID characterId, Kind kind, Instant from, Instant to) {
    }

    private final JdbcClient jdbc;

    CharacterOrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The open orders as ESI lists them now. One that was open and is not listed is gone until the history says more. */
    @Transactional
    public void storeOpen(UUID characterId, List<CharacterMarketOrder> orders, Instant now) {
        orders.forEach(order -> upsert(characterId, order, "open", now));
        jdbc.sql("""
                UPDATE character_order SET state = 'gone'
                WHERE character_id = :character AND state = 'open' AND order_id <> ALL(:ids)""")
                .param("character", characterId)
                .param("ids", orders.stream().map(CharacterMarketOrder::orderId).toArray(Long[]::new))
                .update();
        succeeded(characterId, Kind.ORDERS, now);
    }

    @Transactional
    public void storeHistory(UUID characterId, List<CharacterMarketOrder> orders, Instant now) {
        orders.forEach(order -> upsert(characterId, order, order.state(), now));
        succeeded(characterId, Kind.HISTORY, now);
    }

    private void upsert(UUID characterId, CharacterMarketOrder order, String state, Instant now) {
        // an order never opens again: a list of open orders that is older than the history does not undo it
        jdbc.sql("""
                INSERT INTO character_order (character_id, order_id, type_id, location_id, region_id, is_buy, order_range,
                    price, volume_remain, volume_total, min_volume, escrow, duration_days, issued, state, first_seen, last_seen)
                VALUES (:character, :order, :type, :location, :region, :buy, :range, :price, :remain, :total, :minimum,
                    :escrow, :duration, :issued, :state, :now, :now)
                ON CONFLICT (character_id, order_id) DO UPDATE SET price = excluded.price,
                    volume_remain = excluded.volume_remain, escrow = excluded.escrow, order_range = excluded.order_range,
                    min_volume = excluded.min_volume, duration_days = excluded.duration_days, issued = excluded.issued,
                    last_seen = excluded.last_seen,
                    state = CASE WHEN excluded.state = 'open' AND character_order.state IN ('cancelled', 'expired')
                                 THEN character_order.state ELSE excluded.state END""")
                .param("character", characterId).param("order", order.orderId()).param("type", order.typeId())
                .param("location", order.locationId()).param("region", order.regionId()).param("buy", order.buy())
                .param("range", order.range()).param("price", order.price()).param("remain", order.volumeRemain())
                .param("total", order.volumeTotal()).param("minimum", order.minVolume()).param("escrow", order.escrow())
                .param("duration", order.duration()).param("issued", at(order.issued())).param("state", state)
                .param("now", at(now)).update();
        jdbc.sql("""
                INSERT INTO character_order_price (character_id, order_id, seen_at, issued, price)
                SELECT :character, :order, :now, :issued, :price
                WHERE :price IS DISTINCT FROM (SELECT price FROM character_order_price
                    WHERE character_id = :character AND order_id = :order ORDER BY seen_at DESC LIMIT 1)""")
                .param("character", characterId).param("order", order.orderId()).param("now", at(now))
                .param("issued", at(order.issued())).param("price", order.price()).update();
    }

    @Transactional
    public void storeTransactions(UUID characterId, List<WalletTransaction> transactions, Instant now) {
        for (var t : transactions) {
            jdbc.sql("""
                    INSERT INTO character_wallet_transaction (character_id, transaction_id, occurred_at, type_id,
                        location_id, quantity, unit_price, is_buy, journal_ref_id)
                    VALUES (:character, :id, :at, :type, :location, :quantity, :price, :buy, :journal)
                    ON CONFLICT DO NOTHING""")
                    .param("character", characterId).param("id", t.transactionId()).param("at", at(t.date()))
                    .param("type", t.typeId()).param("location", t.locationId()).param("quantity", t.quantity())
                    .param("price", t.unitPrice()).param("buy", t.buy()).param("journal", t.journalRefId()).update();
        }
        succeeded(characterId, Kind.TRANSACTIONS, now);
    }

    @Transactional
    public void storeJournal(UUID characterId, List<WalletJournalEntry> entries, Instant now) {
        for (var e : entries) {
            jdbc.sql("""
                    INSERT INTO character_wallet_journal (character_id, entry_id, occurred_at, ref_type, amount, tax,
                        context_id, context_id_type)
                    VALUES (:character, :id, :at, :refType, :amount, :tax, :context, :contextType)
                    ON CONFLICT DO NOTHING""")
                    .param("character", characterId).param("id", e.id()).param("at", at(e.date()))
                    .param("refType", e.refType()).param("amount", e.amount()).param("tax", e.tax())
                    .param("context", e.contextId()).param("contextType", e.contextIdType()).update();
        }
        succeeded(characterId, Kind.JOURNAL, now);
    }

    public long newestTransaction(UUID characterId) {
        return jdbc.sql("SELECT coalesce(max(transaction_id), 0) FROM character_wallet_transaction WHERE character_id = ?")
                .param(characterId).query(Long.class).single();
    }

    /** ESI said what is stored is still current. */
    public void unchanged(UUID characterId, Kind kind, Instant now) {
        jdbc.sql("""
                UPDATE character_fetch SET fetched_at = :now, attempted_at = :now, problem = NULL
                WHERE character_id = :character AND kind = :kind""")
                .param("character", characterId).param("kind", kind.stored()).param("now", at(now)).update();
    }

    public void failed(UUID characterId, Kind kind, Instant now, String problem) {
        jdbc.sql("""
                INSERT INTO character_fetch (character_id, kind, attempted_at, problem) VALUES (:character, :kind, :now, :problem)
                ON CONFLICT (character_id, kind) DO UPDATE SET attempted_at = :now, problem = :problem""")
                .param("character", characterId).param("kind", kind.stored()).param("now", at(now)).param("problem", problem)
                .update();
    }

    private void succeeded(UUID characterId, Kind kind, Instant now) {
        jdbc.sql("""
                INSERT INTO character_fetch (character_id, kind, fetched_at, changed_at, attempted_at)
                VALUES (:character, :kind, :now, :now, :now)
                ON CONFLICT (character_id, kind) DO UPDATE SET fetched_at = :now, changed_at = :now, attempted_at = :now,
                    problem = NULL""")
                .param("character", characterId).param("kind", kind.stored()).param("now", at(now)).update();
    }

    public void addGap(UUID characterId, Kind kind, Instant from, Instant to) {
        jdbc.sql("INSERT INTO character_market_gap (character_id, kind, from_at, to_at) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING")
                .params(characterId, kind.stored(), at(from), at(to)).update();
    }

    public Optional<FetchState> state(UUID characterId, Kind kind) {
        return states(List.of(characterId)).stream().filter(state -> state.kind() == kind).findFirst();
    }

    public List<FetchState> states(Collection<UUID> characterIds) {
        return jdbc.sql("""
                SELECT character_id, kind, fetched_at, changed_at, problem FROM character_fetch
                WHERE character_id = ANY(:ids) AND kind = ANY(:kinds)""")
                .param("ids", characterIds.toArray(UUID[]::new))
                .param("kinds", java.util.Arrays.stream(Kind.values()).map(Kind::stored).toArray(String[]::new))
                .query((rs, row) -> new FetchState(rs.getObject(1, UUID.class), kindOf(rs.getString(2)),
                        instant(rs.getTimestamp(3)), instant(rs.getTimestamp(4)), rs.getString(5)))
                .list();
    }

    public List<OpenOrder> openOrders(Collection<UUID> characterIds) {
        return jdbc.sql("""
                SELECT o.character_id, o.order_id, o.type_id, t."typeName", o.location_id, s."stationName", o.is_buy,
                    o.price, o.volume_remain, o.volume_total, o.issued + make_interval(days => o.duration_days)
                FROM character_order o
                LEFT JOIN sde."invTypes" t ON t."typeID" = o.type_id
                LEFT JOIN sde."staStations" s ON s."stationID" = o.location_id
                WHERE o.character_id = ANY(:ids) AND o.state = 'open'
                ORDER BY t."typeName", s."stationName", o.order_id""")
                .param("ids", characterIds.toArray(UUID[]::new))
                .query((rs, row) -> new OpenOrder(rs.getObject(1, UUID.class), rs.getLong(2), rs.getInt(3), rs.getString(4),
                        rs.getLong(5), rs.getString(6), rs.getBoolean(7), rs.getBigDecimal(8), rs.getLong(9),
                        rs.getLong(10), instant(rs.getTimestamp(11))))
                .list();
    }

    public List<Gap> gaps(Collection<UUID> characterIds) {
        return jdbc.sql("""
                SELECT character_id, kind, from_at, to_at FROM character_market_gap WHERE character_id = ANY(:ids)
                ORDER BY from_at DESC""")
                .param("ids", characterIds.toArray(UUID[]::new))
                .query((rs, row) -> new Gap(rs.getObject(1, UUID.class), kindOf(rs.getString(2)),
                        instant(rs.getTimestamp(3)), instant(rs.getTimestamp(4))))
                .list();
    }

    private static Kind kindOf(String stored) {
        return java.util.Arrays.stream(Kind.values()).filter(kind -> kind.stored().equals(stored)).findFirst().orElseThrow();
    }

    private static Timestamp at(Instant instant) {
        return Timestamp.from(instant);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
