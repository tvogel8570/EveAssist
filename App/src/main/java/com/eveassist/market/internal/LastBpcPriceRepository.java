package com.eveassist.market.internal;

import com.eveassist.market.BpcQuote;
import com.eveassist.sde.TypeId;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * The last price found for each blueprint copy in a region's contracts, kept after the contracts have gone
 * ({@code bpc_price_last}). Public data, so there is no viewer.
 */
@Repository
public class LastBpcPriceRepository {

    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    LastBpcPriceRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    /** Replaces the rows of these quotes, and leaves those of other blueprints as they are. */
    @Transactional
    public void record(int regionId, Collection<BpcQuote> quotes) {
        batch.batchUpdate("""
                INSERT INTO bpc_price_last (region_id, type_id, me, te, per_run, match, offers, runs_offered, as_of)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (region_id, type_id, me, te) DO UPDATE SET per_run = excluded.per_run, match = excluded.match,
                    offers = excluded.offers, runs_offered = excluded.runs_offered, as_of = excluded.as_of
                """, List.copyOf(quotes), 1000, (statement, quote) -> {
            statement.setInt(1, regionId);
            statement.setInt(2, quote.type().value());
            statement.setInt(3, quote.me());
            statement.setInt(4, quote.te());
            statement.setBigDecimal(5, quote.perRun());
            statement.setString(6, quote.match().name());
            statement.setInt(7, quote.offers());
            statement.setLong(8, quote.runsOffered());
            statement.setTimestamp(9, Timestamp.from(quote.asOf()));
        });
    }

    /** The last quotes kept for these blueprints at this ME and TE. A blueprint never priced has no entry. */
    public Map<TypeId, BpcQuote> read(int regionId, Collection<TypeId> blueprints, int me, int te) {
        if (blueprints.isEmpty()) {
            return Map.of();
        }
        var result = new HashMap<TypeId, BpcQuote>();
        jdbc.sql("""
                SELECT type_id, per_run, match, offers, runs_offered, as_of FROM bpc_price_last
                WHERE region_id = :region AND me = :me AND te = :te AND type_id IN (:types)
                """).param("region", regionId).param("me", me).param("te", te)
                .param("types", blueprints.stream().map(TypeId::value).toList())
                .query((rs, row) -> {
                    var type = new TypeId(rs.getInt("type_id"));
                    result.put(type, new BpcQuote(type, me, te, rs.getBigDecimal("per_run"),
                            BpcQuote.Match.valueOf(rs.getString("match")), rs.getInt("offers"), rs.getLong("runs_offered"),
                            rs.getTimestamp("as_of").toInstant()));
                    return null;
                }).list();
        return result;
    }
}
