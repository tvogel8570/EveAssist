package com.eveassist.industry.internal.facility.persistence;

import com.eveassist.identity.AccountDataSource;
import com.eveassist.identity.AccountId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The account's facilities with every value typed for them, for the export and the deletion count. */
@Component
class FacilitiesAccountData implements AccountDataSource {

    private final JdbcClient jdbc;

    FacilitiesAccountData(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, List<Map<String, Object>>> sections(AccountId account) {
        var rows = jdbc.sql("""
                SELECT public_id, name, structure_type, structure_material_percent, rig_material_percent, structure_time_percent,
                    rig_time_percent, structure_cost_percent, system_cost_index_percent, tax_percent, scc_surcharge_percent,
                    created_at, updated_at, index_entered_at
                FROM facility WHERE owner_account_id = :owner ORDER BY name, public_id
                """)
                .param("owner", account.value())
                .query((rs, n) -> {
                    var line = new LinkedHashMap<String, Object>();
                    line.put("id", rs.getString("public_id"));
                    line.put("name", rs.getString("name"));
                    line.put("structureType", rs.getString("structure_type"));
                    line.put("structureMaterialPercent", rs.getBigDecimal("structure_material_percent"));
                    line.put("rigMaterialPercent", rs.getBigDecimal("rig_material_percent"));
                    line.put("structureTimePercent", rs.getBigDecimal("structure_time_percent"));
                    line.put("rigTimePercent", rs.getBigDecimal("rig_time_percent"));
                    line.put("structureCostPercent", rs.getBigDecimal("structure_cost_percent"));
                    line.put("systemCostIndexPercent", rs.getBigDecimal("system_cost_index_percent"));
                    line.put("taxPercent", rs.getBigDecimal("tax_percent"));
                    line.put("sccSurchargePercent", rs.getBigDecimal("scc_surcharge_percent"));
                    line.put("createdAt", time(rs, "created_at"));
                    line.put("updatedAt", time(rs, "updated_at"));
                    line.put("costIndexEnteredAt", time(rs, "index_entered_at"));
                    return (Map<String, Object>) line;
                }).list();
        return Map.of("facilities", rows);
    }

    private static String time(ResultSet rs, String column) throws SQLException {
        return rs.getTimestamp(column).toInstant().toString();
    }
}
