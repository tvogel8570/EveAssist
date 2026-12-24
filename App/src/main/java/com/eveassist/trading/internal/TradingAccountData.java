package com.eveassist.trading.internal;

import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.AccountDataSource;
import com.eveassist.identity.AccountId;
import com.eveassist.identity.Viewer;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The collected orders and wallet rows, for the export. Unlike other data from ESI they are in it, because ESI cannot give
 * them again after 30 or 90 days.
 */
@Component
class TradingAccountData implements AccountDataSource {

    private static final Map<String, String> SECTIONS = new LinkedHashMap<>();

    static {
        SECTIONS.put("marketOrders", "SELECT * FROM character_order WHERE character_id = ANY(:ids) ORDER BY character_id, order_id");
        SECTIONS.put("marketOrderPrices",
                "SELECT * FROM character_order_price WHERE character_id = ANY(:ids) ORDER BY character_id, order_id, seen_at");
        SECTIONS.put("walletTransactions",
                "SELECT * FROM character_wallet_transaction WHERE character_id = ANY(:ids) ORDER BY character_id, transaction_id");
        SECTIONS.put("walletJournal",
                "SELECT * FROM character_wallet_journal WHERE character_id = ANY(:ids) ORDER BY character_id, entry_id");
        SECTIONS.put("marketGaps",
                "SELECT * FROM character_market_gap WHERE character_id = ANY(:ids) ORDER BY character_id, from_at");
        SECTIONS.put("marketCollection",
                "SELECT character_id, turned_on_at FROM trading_consent WHERE character_id = ANY(:ids) ORDER BY character_id");
    }

    private final LinkedCharacters characters;
    private final JdbcClient jdbc;

    TradingAccountData(LinkedCharacters characters, JdbcClient jdbc) {
        this.characters = characters;
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, List<Map<String, Object>>> sections(AccountId account) {
        var names = characters.of(new Viewer(account)).stream()
                .collect(Collectors.toMap(LinkedCharacter::id, LinkedCharacter::name));
        var ids = names.keySet().toArray(UUID[]::new);
        var all = new LinkedHashMap<String, List<Map<String, Object>>>();
        SECTIONS.forEach((section, sql) -> all.put(section, jdbc.sql(sql).param("ids", ids).query().listOfRows().stream()
                .map(row -> export(row, names)).toList()));
        return all;
    }

    private static Map<String, Object> export(Map<String, Object> row, Map<UUID, String> names) {
        var exported = new LinkedHashMap<String, Object>();
        row.forEach((column, value) -> {
            if (column.equals("character_id")) {
                exported.put("character", names.get((UUID) value));
            } else {
                exported.put(column, value instanceof Timestamp time ? time.toInstant().toString() : value);
            }
        });
        return exported;
    }
}
