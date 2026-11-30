package com.eveassist.industry.internal.project.quote.persistence;

import com.eveassist.identity.AccountDataSource;
import com.eveassist.identity.AccountId;
import com.eveassist.industry.internal.project.persistence.DocumentJson;
import com.eveassist.industry.internal.project.quote.application.QuoteLines;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The account's quotes, for the export and the deletion count: what each says to its buyer, what it cost to deliver, and the
 * inputs frozen when it was issued, with item names beside the type ids. Their costings and traces are left out.
 */
@Component
class QuotesAccountData implements AccountDataSource {

    private final JdbcClient jdbc;
    private final QuoteLines lines;
    private final SdeService sde;

    QuotesAccountData(JdbcClient jdbc, QuoteLines lines, SdeService sde) {
        this.jdbc = jdbc;
        this.lines = lines;
        this.sde = sde;
    }

    @Override
    public Map<String, List<Map<String, Object>>> sections(AccountId account) {
        var rows = jdbc.sql("""
                SELECT p.public_id, p.name, q.number, q.issued_at, q.expires_at, q.buyer_name, q.note, q.mode, q.price,
                    c.delivered_cost, q.inputs_format_version, q.inputs::text AS inputs
                FROM project_quote q JOIN project p ON p.id = q.project_id LEFT JOIN project_costing c ON c.quote_id = q.id
                WHERE p.owner_account_id = :owner ORDER BY p.name, p.id, q.number
                """)
                .param("owner", account.value())
                .query((rs, n) -> quote(rs)).list();
        return Map.of("quotes", rows);
    }

    private Map<String, Object> quote(ResultSet rs) throws SQLException {
        var inputs = DocumentJson.readInputs(rs.getInt("inputs_format_version"), rs.getString("inputs"));
        var priced = lines.of(rs.getBigDecimal("price"), inputs);
        var line = new LinkedHashMap<String, Object>();
        line.put("project", rs.getString("name"));
        line.put("projectId", rs.getString("public_id"));
        line.put("number", rs.getInt("number"));
        line.put("issuedAt", rs.getTimestamp("issued_at").toInstant().toString());
        var expires = rs.getTimestamp("expires_at");
        line.put("expiresAt", expires == null ? null : expires.toInstant().toString());
        line.put("buyerName", rs.getString("buyer_name"));
        line.put("note", rs.getString("note"));
        line.put("mode", rs.getString("mode"));
        line.put("price", rs.getBigDecimal("price"));
        line.put("deliveredCost", rs.getBigDecimal("delivered_cost"));
        line.put("lines", priced.lines().stream().map(each -> {
            var row = new LinkedHashMap<String, Object>();
            row.put("name", each.name());
            row.put("quantity", each.quantity());
            row.put("unitPrice", each.unitPrice());
            row.put("extension", each.extension());
            return row;
        }).toList());
        line.put("pricedEvenly", priced.evenly());
        var frozen = DocumentJson.asMap(inputs);
        name(frozen);
        line.put("inputs", frozen);
        return line;
    }

    /**
     * Puts the item's name beside every type id of the inputs: a "type" or "skill" of any row at any depth, and the bought
     * parts, which are stored as bare ids and become rows.
     */
    private void name(Object node) {
        if (node instanceof List<?> list) {
            list.forEach(this::name);
        } else if (node instanceof Map<?, ?>) {
            @SuppressWarnings("unchecked")
            var map = (Map<String, Object>) node;
            map.values().forEach(this::name);
            if (map.get("boughtParts") instanceof List<?> parts) {
                map.put("boughtParts", parts.stream().map(id -> {
                    var row = new LinkedHashMap<String, Object>();
                    row.put("type", id);
                    row.put("name", itemName(((Number) id).intValue()));
                    return row;
                }).toList());
            }
            var id = map.containsKey("type") ? map.get("type") : map.get("skill");
            if (id instanceof Number number) {
                map.put("name", itemName(number.intValue()));
            }
        }
    }

    /** Null for a type the game data no longer has, as in the other exports. */
    private String itemName(int type) {
        return sde.itemType(new TypeId(type)).map(item -> item.name()).orElse(null);
    }
}
