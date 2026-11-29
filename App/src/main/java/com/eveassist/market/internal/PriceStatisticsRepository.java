package com.eveassist.market.internal;

import com.eveassist.sde.TypeId;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** EveAssist's own price history: samples, days and months. Public data, so no call takes a viewer. */
@Repository
public class PriceStatisticsRepository {

    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    PriceStatisticsRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    /** Keeps what one load gave each item, until its day is summed up. */
    @Transactional
    public void record(int regionId, Map<TypeId, SnapshotPrice> prices, Instant takenAt) {
        batch.batchUpdate("INSERT INTO market_price_sample (region_id, taken_at, type_id, sell, buy) VALUES (?, ?, ?, ?, ?)",
                prices.entrySet(), 1000, (statement, price) -> {
                    statement.setInt(1, regionId);
                    statement.setTimestamp(2, Timestamp.from(takenAt));
                    statement.setInt(3, price.getKey().value());
                    statement.setBigDecimal(4, price.getValue().sell());
                    statement.setBigDecimal(5, price.getValue().buy());
                });
    }

    /**
     * Sums up every day before {@code today} that still has samples, removes those samples, and summarises the finished
     * months again from their days. A stored month is never replaced by one with fewer samples, because the oldest days
     * of a month are removed while its later days are still kept. All of it in one transaction, so a day is summed up
     * exactly once.
     *
     * @return how many rows of days were written
     */
    @Transactional
    public int sumUp(int regionId, LocalDate today) {
        var startOfToday = Timestamp.from(today.atStartOfDay().toInstant(ZoneOffset.UTC));
        int days = jdbc.sql("""
                WITH sample AS (
                    SELECT type_id, (taken_at AT TIME ZONE 'UTC')::date AS day, taken_at, sell, buy FROM market_price_sample
                    WHERE region_id = :region AND taken_at < :today),
                loaded AS (SELECT day, count(DISTINCT taken_at) AS loads FROM sample GROUP BY day)
                INSERT INTO market_price_day
                    (region_id, type_id, day, is_buy, loads, samples, mean, std_dev, median, highest, lowest)
                SELECT :region, s.type_id, s.day, side.is_buy, l.loads, count(*), round(avg(side.price), 6),
                    round(stddev_pop(side.price), 6),
                    round(percentile_cont(0.5) WITHIN GROUP (ORDER BY side.price)::numeric, 2),
                    max(side.price), min(side.price)
                FROM sample s
                JOIN loaded l ON l.day = s.day
                CROSS JOIN LATERAL (VALUES (false, s.sell), (true, s.buy)) AS side (is_buy, price)
                WHERE side.price IS NOT NULL
                GROUP BY s.type_id, s.day, side.is_buy, l.loads
                """).param("region", regionId).param("today", startOfToday).update();
        jdbc.sql("DELETE FROM market_price_sample WHERE region_id = :region AND taken_at < :today")
                .param("region", regionId).param("today", startOfToday).update();
        if (days > 0) {
            summariseMonths(regionId, today.withDayOfMonth(1));
        }
        return days;
    }

    private void summariseMonths(int regionId, LocalDate thisMonth) {
        jdbc.sql("""
                WITH d AS (
                    SELECT *, date_trunc('month', day)::date AS month FROM market_price_day
                    WHERE region_id = :region AND day < :thisMonth),
                m AS (
                    SELECT type_id, month, is_buy, count(*) AS days, sum(loads) AS loads, sum(samples) AS samples,
                        sum(mean * samples) / sum(samples) AS mean,
                        percentile_cont(0.5) WITHIN GROUP (ORDER BY median) AS median_of_days,
                        max(highest) AS highest, min(lowest) AS lowest
                    FROM d GROUP BY type_id, month, is_buy),
                spread AS (
                    -- each day's own variance, and how far its mean is from the month's
                    SELECT d.type_id, d.month, d.is_buy,
                        sum(d.samples * (d.std_dev * d.std_dev + (d.mean - m.mean) * (d.mean - m.mean))) / sum(d.samples)
                            AS variance
                    FROM d JOIN m USING (type_id, month, is_buy) GROUP BY d.type_id, d.month, d.is_buy)
                INSERT INTO market_price_month AS stored
                    (region_id, type_id, month, is_buy, days, loads, samples, mean, std_dev, median_of_days, highest, lowest)
                SELECT :region, type_id, month, is_buy, days, loads, samples, round(mean, 6), round(sqrt(variance), 6),
                    round(median_of_days::numeric, 2), highest, lowest
                FROM m JOIN spread USING (type_id, month, is_buy)
                ON CONFLICT (region_id, type_id, month, is_buy) DO UPDATE SET days = excluded.days, loads = excluded.loads,
                    samples = excluded.samples, mean = excluded.mean, std_dev = excluded.std_dev,
                    median_of_days = excluded.median_of_days, highest = excluded.highest, lowest = excluded.lowest
                WHERE excluded.samples >= stored.samples
                """).param("region", regionId).param("thisMonth", Date.valueOf(thisMonth)).update();
    }

    /** Removes the region's days and months that are older than the oldest kept. */
    @Transactional
    public void purge(int regionId, LocalDate oldestDay, LocalDate oldestMonth) {
        jdbc.sql("DELETE FROM market_price_day WHERE region_id = :region AND day < :oldest")
                .param("region", regionId).param("oldest", Date.valueOf(oldestDay)).update();
        jdbc.sql("DELETE FROM market_price_month WHERE region_id = :region AND month < :oldest")
                .param("region", regionId).param("oldest", Date.valueOf(oldestMonth)).update();
    }

    /** How many samples of the item are waiting for their day to be over. */
    public int waiting(int regionId, TypeId type) {
        return jdbc.sql("SELECT count(*) FROM market_price_sample WHERE region_id = :region AND type_id = :type")
                .param("region", regionId).param("type", type.value()).query(Integer.class).single();
    }

    /** The item's stored days, oldest first, the sell side before the buy side. */
    public List<PriceStatistic> days(int regionId, TypeId type) {
        return statistics("""
                SELECT day AS from_date, is_buy, 1 AS days, loads, samples, mean, std_dev, median AS middle, highest, lowest
                FROM market_price_day WHERE region_id = :region AND type_id = :type ORDER BY day, is_buy
                """, regionId, type);
    }

    /** The item's stored months, oldest first, the sell side before the buy side. */
    public List<PriceStatistic> months(int regionId, TypeId type) {
        return statistics("""
                SELECT month AS from_date, is_buy, days, loads, samples, mean, std_dev, median_of_days AS middle, highest, lowest
                FROM market_price_month WHERE region_id = :region AND type_id = :type ORDER BY month, is_buy
                """, regionId, type);
    }

    private List<PriceStatistic> statistics(String sql, int regionId, TypeId type) {
        return jdbc.sql(sql).param("region", regionId).param("type", type.value())
                .query((rs, row) -> new PriceStatistic(rs.getDate("from_date").toLocalDate(), rs.getBoolean("is_buy"),
                        rs.getInt("days"), rs.getInt("loads"), rs.getInt("samples"), rs.getBigDecimal("mean"),
                        rs.getBigDecimal("std_dev"), rs.getBigDecimal("middle"), rs.getBigDecimal("highest"),
                        rs.getBigDecimal("lowest")))
                .list();
    }
}
