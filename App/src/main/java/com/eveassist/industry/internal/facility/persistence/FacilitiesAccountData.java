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

/**
 * The account's facilities with every value typed for them (their own cost indices, rigs and taxes included), and the
 * cost indices typed for solar systems, for the export and the deletion count.
 */
@Component
class FacilitiesAccountData implements AccountDataSource {

    private final JdbcClient jdbc;

    FacilitiesAccountData(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, List<Map<String, Object>>> sections(AccountId account) {
        var rows = jdbc.sql("""
                SELECT id, public_id, name, structure_type, structure_type_id, structure_bonuses_typed, structure_material_percent, rig_material_percent, structure_time_percent,
                    rig_time_percent, structure_cost_percent, scc_surcharge_percent, solar_system_id, security_band, location_id, created_at,
                    updated_at
                FROM facility WHERE owner_account_id = :owner ORDER BY name, public_id
                """)
                .param("owner", account.value())
                .query((rs, n) -> {
                    long id = rs.getLong("id");
                    var line = new LinkedHashMap<String, Object>();
                    line.put("id", rs.getString("public_id"));
                    line.put("name", rs.getString("name"));
                    line.put("structureType", rs.getString("structure_type"));
                    line.put("structureTypeId", rs.getObject("structure_type_id", Integer.class));
                    line.put("structureBonusesTyped", rs.getBoolean("structure_bonuses_typed"));
                    line.put("structureMaterialPercent", rs.getBigDecimal("structure_material_percent"));
                    line.put("rigMaterialPercent", rs.getBigDecimal("rig_material_percent"));
                    line.put("structureTimePercent", rs.getBigDecimal("structure_time_percent"));
                    line.put("rigTimePercent", rs.getBigDecimal("rig_time_percent"));
                    line.put("structureCostPercent", rs.getBigDecimal("structure_cost_percent"));
                    line.put("sccSurchargePercent", rs.getBigDecimal("scc_surcharge_percent"));
                    line.put("solarSystemId", rs.getObject("solar_system_id", Integer.class));
                    line.put("securityBand", rs.getString("security_band"));
                    line.put("locationId", rs.getObject("location_id", Long.class));
                    line.put("createdAt", time(rs, "created_at"));
                    line.put("updatedAt", time(rs, "updated_at"));
                    line.put("id_", id);
                    return (Map<String, Object>) line;
                }).list();
        for (var line : rows) {
            long id = (Long) line.remove("id_");
            line.put("costIndices", jdbc.sql("""
                    SELECT activity, index_percent, entered_at FROM facility_index WHERE facility_id = :id ORDER BY activity
                    """).param("id", id).query((rs, n) -> {
                        var index = new LinkedHashMap<String, Object>();
                        index.put("activity", rs.getString("activity"));
                        index.put("percent", rs.getBigDecimal("index_percent"));
                        index.put("enteredAt", time(rs, "entered_at"));
                        return (Map<String, Object>) index;
                    }).list());
            line.put("services", jdbc.sql("SELECT service FROM facility_service WHERE facility_id = :id ORDER BY service")
                    .param("id", id).query(String.class).list());
            line.put("rigTypeIds", jdbc.sql("SELECT rig_type_id FROM facility_rig WHERE facility_id = :id ORDER BY slot")
                    .param("id", id).query(Integer.class).list());
            line.put("taxes", jdbc.sql("SELECT category, tax_percent FROM facility_tax WHERE facility_id = :id ORDER BY category")
                    .param("id", id).query((rs, n) -> {
                        var tax = new LinkedHashMap<String, Object>();
                        tax.put("category", rs.getString("category"));
                        tax.put("percent", rs.getBigDecimal("tax_percent"));
                        return (Map<String, Object>) tax;
                    }).list());
        }
        var systems = jdbc.sql("""
                SELECT solar_system_id, activity, index_percent, entered_at FROM system_index
                WHERE owner_account_id = :owner ORDER BY solar_system_id, activity
                """).param("owner", account.value()).query((rs, n) -> {
                    var index = new LinkedHashMap<String, Object>();
                    index.put("solarSystemId", rs.getInt("solar_system_id"));
                    index.put("activity", rs.getString("activity"));
                    index.put("percent", rs.getBigDecimal("index_percent"));
                    index.put("enteredAt", time(rs, "entered_at"));
                    return (Map<String, Object>) index;
                }).list();
        return Map.of("facilities", rows, "systemCostIndices", systems);
    }

    private static String time(ResultSet rs, String column) throws SQLException {
        return rs.getTimestamp(column).toInstant().toString();
    }
}
