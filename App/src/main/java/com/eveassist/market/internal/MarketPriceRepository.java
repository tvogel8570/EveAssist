package com.eveassist.market.internal;

import com.eveassist.sde.TypeId;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The price snapshot of each region ({@code market_price}). Public data, so no call takes a viewer. */
@Repository
public class MarketPriceRepository {

    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    MarketPriceRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    /** Makes the region hold exactly these prices. Readers see the old prices until all the new ones are there. */
    @Transactional
    public void replace(int regionId, Map<TypeId, SnapshotPrice> prices, Instant asOf) {
        jdbc.sql("DELETE FROM market_price WHERE region_id = :region").param("region", regionId).update();
        batch.batchUpdate("INSERT INTO market_price (region_id, type_id, sell, buy, as_of) VALUES (?, ?, ?, ?, ?)",
                prices.entrySet(), 1000, (statement, price) -> {
                    statement.setInt(1, regionId);
                    statement.setInt(2, price.getKey().value());
                    statement.setBigDecimal(3, price.getValue().sell());
                    statement.setBigDecimal(4, price.getValue().buy());
                    statement.setTimestamp(5, Timestamp.from(asOf));
                });
    }

    /** Says that the region's prices are still current at that time, and gives how many there are. */
    public int confirm(int regionId, Instant at) {
        return jdbc.sql("UPDATE market_price SET as_of = :at WHERE region_id = :region")
                .param("at", Timestamp.from(at)).param("region", regionId).update();
    }

    /** The stored price of each item that has one. */
    public Map<TypeId, SnapshotPrice> pricesOf(int regionId, Collection<TypeId> types) {
        var result = new HashMap<TypeId, SnapshotPrice>();
        if (!types.isEmpty()) {
            jdbc.sql("SELECT type_id, sell, buy FROM market_price WHERE region_id = :region AND type_id IN (:types)")
                    .param("region", regionId).param("types", types.stream().map(TypeId::value).toList())
                    .query(rs -> {
                        result.put(new TypeId(rs.getInt("type_id")),
                                new SnapshotPrice(rs.getBigDecimal("sell"), rs.getBigDecimal("buy")));
                    });
        }
        return result;
    }

    /** How current the region's prices are, or empty if it has none. */
    public Optional<Instant> asOf(int regionId) {
        List<Timestamp> times = jdbc.sql("SELECT as_of FROM market_price WHERE region_id = :region LIMIT 1")
                .param("region", regionId).query(Timestamp.class).list();
        return times.stream().findFirst().map(Timestamp::toInstant);
    }
}
