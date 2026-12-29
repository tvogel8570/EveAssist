package com.eveassist.market.internal;

import com.eveassist.esi.MarketHistoryDay;
import com.eveassist.market.DailyPrice;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Market history by day and by month, and when each item was read. Public data, so no call takes a viewer. */
@Repository
public class MarketHistoryRepository {

    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    MarketHistoryRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    /**
     * Stores what ESI gave for one item. The days become exactly these. A month's summary replaces the stored one unless it
     * has fewer days traded, because the oldest month in ESI's answer can be cut short.
     */
    @Transactional
    public void store(int regionId, TypeId type, List<MarketHistoryDay> days, List<MonthSummary> months, Instant fetchedAt) {
        batch.batchUpdate("""
                INSERT INTO market_history_month AS stored
                    (region_id, type_id, month, volume, days_traded, average, highest, lowest, order_count)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (region_id, type_id, month) DO UPDATE SET volume = excluded.volume,
                    days_traded = excluded.days_traded, average = excluded.average, highest = excluded.highest,
                    lowest = excluded.lowest, order_count = excluded.order_count
                WHERE excluded.days_traded >= stored.days_traded
                """, months, 1000, (statement, month) -> {
            statement.setInt(1, regionId);
            statement.setInt(2, type.value());
            statement.setDate(3, Date.valueOf(month.month()));
            statement.setLong(4, month.volume());
            statement.setInt(5, month.daysTraded());
            statement.setBigDecimal(6, month.average());
            statement.setBigDecimal(7, month.highest());
            statement.setBigDecimal(8, month.lowest());
            statement.setLong(9, month.orderCount());
        });
        jdbc.sql("DELETE FROM market_history WHERE region_id = :region AND type_id = :type")
                .param("region", regionId).param("type", type.value()).update();
        batch.batchUpdate("""
                INSERT INTO market_history (region_id, type_id, day, volume, average, highest, lowest, order_count)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, days, 1000, (statement, day) -> {
            statement.setInt(1, regionId);
            statement.setInt(2, type.value());
            statement.setDate(3, Date.valueOf(day.day()));
            statement.setLong(4, day.volume());
            statement.setBigDecimal(5, day.average());
            statement.setBigDecimal(6, day.highest());
            statement.setBigDecimal(7, day.lowest());
            statement.setLong(8, day.orderCount());
        });
        jdbc.sql("""
                INSERT INTO market_history_fetch (region_id, type_id, fetched_at) VALUES (:region, :type, :at)
                ON CONFLICT (region_id, type_id) DO UPDATE SET fetched_at = excluded.fetched_at
                """).param("region", regionId).param("type", type.value()).param("at", Timestamp.from(fetchedAt)).update();
    }

    /** Removes the region's days and months that are older than the oldest kept, of every item. */
    @Transactional
    public void purge(int regionId, LocalDate oldestDay, LocalDate oldestMonth) {
        jdbc.sql("DELETE FROM market_history WHERE region_id = :region AND day < :oldest")
                .param("region", regionId).param("oldest", Date.valueOf(oldestDay)).update();
        jdbc.sql("DELETE FROM market_history_month WHERE region_id = :region AND month < :oldest")
                .param("region", regionId).param("oldest", Date.valueOf(oldestMonth)).update();
    }

    /** What an item traded over some days: the days with a trade, the units, and their value at each day's average. */
    public record Total(int daysTraded, BigDecimal units, BigDecimal value) {
    }

    /**
     * The totals of each item that has been read, over the {@code window} days that end with the latest day stored for
     * the region. An item read and not traded in them has zeros. An item never read is left out.
     */
    public Map<TypeId, Total> totals(int regionId, Collection<TypeId> types, int window) {
        var result = new HashMap<TypeId, Total>();
        if (!types.isEmpty()) {
            jdbc.sql("""
                    WITH latest AS (SELECT max(day) AS day FROM market_history WHERE region_id = :region)
                    SELECT f.type_id, count(h.day) AS days, coalesce(sum(h.volume), 0) AS units,
                        coalesce(sum(h.volume * h.average), 0) AS value
                    FROM market_history_fetch f
                    CROSS JOIN latest
                    LEFT JOIN market_history h ON h.region_id = f.region_id AND h.type_id = f.type_id
                        AND h.day > latest.day - :window AND h.day <= latest.day
                    WHERE f.region_id = :region AND f.type_id IN (:types)
                    GROUP BY f.type_id
                    """).param("region", regionId).param("window", window)
                    .param("types", types.stream().map(TypeId::value).toList())
                    .query(rs -> {
                        result.put(new TypeId(rs.getInt("type_id")),
                                new Total(rs.getInt("days"), rs.getBigDecimal("units"), rs.getBigDecimal("value")));
                    });
        }
        return result;
    }

    /**
     * The month summaries of each item that has been read, oldest first, over the {@code count} months that end with the
     * latest month stored for the region. An item read with nothing in them has an empty list. An item never read is left
     * out.
     */
    public Map<TypeId, List<MonthSummary>> months(int regionId, Collection<TypeId> types, int count) {
        var result = new HashMap<TypeId, List<MonthSummary>>();
        if (!types.isEmpty()) {
            jdbc.sql("""
                    WITH latest AS (SELECT max(month) AS month FROM market_history_month WHERE region_id = :region)
                    SELECT f.type_id, m.month, m.volume, m.days_traded, m.average, m.highest, m.lowest, m.order_count
                    FROM market_history_fetch f
                    CROSS JOIN latest
                    LEFT JOIN market_history_month m ON m.region_id = f.region_id AND m.type_id = f.type_id
                        AND m.month > latest.month - make_interval(months => :count) AND m.month <= latest.month
                    WHERE f.region_id = :region AND f.type_id IN (:types)
                    ORDER BY f.type_id, m.month
                    """).param("region", regionId).param("count", count)
                    .param("types", types.stream().map(TypeId::value).toList())
                    .query(rs -> {
                        var of = result.computeIfAbsent(new TypeId(rs.getInt("type_id")), type -> new ArrayList<>());
                        var month = rs.getDate("month");
                        if (month != null) {
                            of.add(new MonthSummary(month.toLocalDate(), rs.getLong("volume"), rs.getInt("days_traded"),
                                    rs.getBigDecimal("average"), rs.getBigDecimal("highest"), rs.getBigDecimal("lowest"),
                                    rs.getLong("order_count")));
                        }
                    });
        }
        return result;
    }

    /**
     * The traded days of each item, oldest first, over the {@code window} days that end with the latest day stored for
     * the region. An item with no trade in them is left out.
     */
    public Map<TypeId, List<DailyPrice>> recentDays(int regionId, Collection<TypeId> types, int window) {
        var result = new HashMap<TypeId, List<DailyPrice>>();
        if (!types.isEmpty()) {
            jdbc.sql("""
                    WITH latest AS (SELECT max(day) AS day FROM market_history WHERE region_id = :region)
                    SELECT h.type_id, latest.day - h.day AS days_back, h.average, h.volume
                    FROM market_history h
                    CROSS JOIN latest
                    WHERE h.region_id = :region AND h.type_id IN (:types) AND h.volume > 0
                        AND h.day > latest.day - :window
                    ORDER BY h.type_id, h.day
                    """).param("region", regionId).param("window", window)
                    .param("types", types.stream().map(TypeId::value).toList())
                    .query(rs -> {
                        result.computeIfAbsent(new TypeId(rs.getInt("type_id")), type -> new ArrayList<>())
                                .add(new DailyPrice(rs.getInt("days_back"), rs.getBigDecimal("average"),
                                        rs.getLong("volume")));
                    });
        }
        return result;
    }

    /** When each item of the region that has been read was last read. */
    public Map<TypeId, Instant> fetchTimes(int regionId) {
        var result = new HashMap<TypeId, Instant>();
        jdbc.sql("SELECT type_id, fetched_at FROM market_history_fetch WHERE region_id = :region").param("region", regionId)
                .query(rs -> {
                    result.put(new TypeId(rs.getInt("type_id")), rs.getTimestamp("fetched_at").toInstant());
                });
        return result;
    }

    /** Says that what is stored for an item that has been read is still current at that time. */
    public void confirm(int regionId, TypeId type, Instant at) {
        jdbc.sql("UPDATE market_history_fetch SET fetched_at = :at WHERE region_id = :region AND type_id = :type")
                .param("at", Timestamp.from(at)).param("region", regionId).param("type", type.value()).update();
    }

    /** When the item was last read, or empty if it never was. */
    public Optional<Instant> fetchedAt(int regionId, TypeId type) {
        return jdbc.sql("SELECT fetched_at FROM market_history_fetch WHERE region_id = :region AND type_id = :type")
                .param("region", regionId).param("type", type.value())
                .query(Timestamp.class).optional().map(Timestamp::toInstant);
    }

    /** The stored days of one item, oldest first. */
    public List<MarketHistoryDay> days(int regionId, TypeId type) {
        return jdbc.sql("""
                SELECT day, average, highest, lowest, volume, order_count FROM market_history
                WHERE region_id = :region AND type_id = :type ORDER BY day
                """).param("region", regionId).param("type", type.value())
                .query((rs, row) -> new MarketHistoryDay(rs.getDate("day").toLocalDate(), rs.getBigDecimal("average"),
                        rs.getBigDecimal("highest"), rs.getBigDecimal("lowest"), rs.getLong("volume"),
                        rs.getLong("order_count")))
                .list();
    }

    /** The stored month summaries of one item, oldest first. */
    public List<MonthSummary> months(int regionId, TypeId type) {
        return jdbc.sql("""
                SELECT month, volume, days_traded, average, highest, lowest, order_count FROM market_history_month
                WHERE region_id = :region AND type_id = :type ORDER BY month
                """).param("region", regionId).param("type", type.value())
                .query((rs, row) -> new MonthSummary(rs.getDate("month").toLocalDate(), rs.getLong("volume"),
                        rs.getInt("days_traded"), rs.getBigDecimal("average"), rs.getBigDecimal("highest"),
                        rs.getBigDecimal("lowest"), rs.getLong("order_count")))
                .list();
    }
}
