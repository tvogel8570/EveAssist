package com.eveassist.industry.internal.analysis.persistence;

import com.eveassist.identity.AccountDataSource;
import com.eveassist.identity.AccountId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * An account's analyses, for the export and the deletion count: what the user chose, the items they marked among them. The
 * result of a run is worked out from public data and those choices, can be had again by running it, and is not listed.
 */
@Component
class AnalysisAccountData implements AccountDataSource {

    private final JdbcClient jdbc;

    AnalysisAccountData(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, List<Map<String, Object>>> sections(AccountId account) {
        var rows = jdbc.sql("""
                SELECT a.id, a.name, f.name AS facility, f.public_id AS facility_id, r.name AS research_facility,
                    r.public_id AS research_facility_id, a.industry_level, a.advanced_industry_level, a.implant_time_percent,
                    a.isk_per_cubic_meter, a.material_price_side, a.parts_mode, a.selling_basis, a.broker_fee_percent,
                    a.sales_tax_percent, a.flat_fee, a.ran_at, a.min_days_traded, a.min_isk_per_day, a.show_unobtainable,
                    a.include_no_margin, a.filter_name, a.filter_groups, a.filter_tech_levels, a.filter_only_invented,
                    a.filter_hide_no_figure, a.filter_only_marked
                FROM analysis a LEFT JOIN facility f ON f.id = a.facility_id LEFT JOIN facility r ON r.id = a.research_facility_id
                WHERE a.owner_account_id = :owner ORDER BY a.name, a.id
                """)
                .param("owner", account.value())
                .query((rs, n) -> {
                    var line = new LinkedHashMap<String, Object>();
                    var analysis = rs.getLong("id");
                    line.put("name", rs.getString("name"));
                    line.put("facility", rs.getString("facility"));
                    line.put("facilityId", rs.getString("facility_id"));
                    line.put("researchFacility", rs.getString("research_facility"));
                    line.put("researchFacilityId", rs.getString("research_facility_id"));
                    line.put("industry", rs.getInt("industry_level"));
                    line.put("advancedIndustry", rs.getInt("advanced_industry_level"));
                    line.put("implantTimePercent", rs.getBigDecimal("implant_time_percent"));
                    line.put("iskPerCubicMeter", rs.getBigDecimal("isk_per_cubic_meter"));
                    line.put("materialPriceBasis", rs.getString("material_price_side"));
                    line.put("parts", rs.getString("parts_mode"));
                    line.put("sellingBasis", rs.getString("selling_basis"));
                    line.put("brokerFeePercent", rs.getBigDecimal("broker_fee_percent"));
                    line.put("salesTaxPercent", rs.getBigDecimal("sales_tax_percent"));
                    line.put("flatFee", rs.getBigDecimal("flat_fee"));
                    line.put("minDaysTraded", rs.getInt("min_days_traded"));
                    line.put("minIskPerDay", rs.getBigDecimal("min_isk_per_day"));
                    line.put("showUnobtainableBlueprints", rs.getBoolean("show_unobtainable"));
                    line.put("includeItemsWithoutMargin", rs.getBoolean("include_no_margin"));
                    line.put("filterName", rs.getString("filter_name"));
                    line.put("filterMarketGroups", java.util.List.of((Integer[]) rs.getArray("filter_groups").getArray()));
                    line.put("filterTechLevels", java.util.List.of((String[]) rs.getArray("filter_tech_levels").getArray()));
                    line.put("filterOnlyInvented", rs.getBoolean("filter_only_invented"));
                    line.put("filterHideNoFigure", rs.getBoolean("filter_hide_no_figure"));
                    line.put("filterOnlyMarked", rs.getBoolean("filter_only_marked"));
                    var ran = rs.getTimestamp("ran_at");
                    line.put("lastRun", ran == null ? null : ran.toInstant().toString());
                    line.put("marketGroups", marketGroups(analysis));
                    line.put("skills", skills(analysis));
                    line.put("markedItems", marks(analysis));
                    return (Map<String, Object>) line;
                }).list();
        return Map.of("analyses", rows);
    }

    private List<Map<String, Object>> marketGroups(long analysis) {
        return jdbc.sql("""
                SELECT b.market_group_id, g."marketGroupName" AS name
                FROM analysis_branch b LEFT JOIN sde."invMarketGroups" g ON g."marketGroupID" = b.market_group_id
                WHERE b.analysis_id = :analysis ORDER BY b.market_group_id
                """)
                .param("analysis", analysis)
                .query((rs, n) -> {
                    var line = new LinkedHashMap<String, Object>();
                    line.put("id", rs.getInt("market_group_id"));
                    line.put("name", rs.getString("name"));
                    return (Map<String, Object>) line;
                }).list();
    }

    private List<Map<String, Object>> skills(long analysis) {
        return jdbc.sql("""
                SELECT s.skill_type_id, t."typeName" AS name, s.level
                FROM analysis_skill s LEFT JOIN sde."invTypes" t ON t."typeID" = s.skill_type_id
                WHERE s.analysis_id = :analysis ORDER BY s.skill_type_id
                """)
                .param("analysis", analysis)
                .query((rs, n) -> {
                    var line = new LinkedHashMap<String, Object>();
                    line.put("typeId", rs.getInt("skill_type_id"));
                    line.put("name", rs.getString("name"));
                    line.put("level", rs.getInt("level"));
                    return (Map<String, Object>) line;
                }).list();
    }

    private List<Map<String, Object>> marks(long analysis) {
        return jdbc.sql("""
                SELECT m.type_id, t."typeName" AS name, m.marked_at, m.margin_when_marked
                FROM analysis_mark m LEFT JOIN sde."invTypes" t ON t."typeID" = m.type_id
                WHERE m.analysis_id = :analysis ORDER BY m.marked_at, m.type_id
                """)
                .param("analysis", analysis)
                .query((rs, n) -> {
                    var line = new LinkedHashMap<String, Object>();
                    line.put("typeId", rs.getInt("type_id"));
                    line.put("name", rs.getString("name"));
                    line.put("markedAt", rs.getTimestamp("marked_at").toInstant().toString());
                    line.put("marginWhenMarkedPercent", rs.getBigDecimal("margin_when_marked"));
                    return (Map<String, Object>) line;
                }).list();
    }
}
