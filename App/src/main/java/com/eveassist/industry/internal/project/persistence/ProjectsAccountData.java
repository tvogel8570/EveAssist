package com.eveassist.industry.internal.project.persistence;

import com.eveassist.identity.AccountDataSource;
import com.eveassist.identity.AccountId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The account's projects, archived ones included, with their settings, builder, products, bought parts, blueprints chosen and
 * prices, for the export and the deletion count. Costings are worked out from these and are left out; quotes are a section of
 * their own.
 */
@Component
class ProjectsAccountData implements AccountDataSource {

    private final JdbcClient jdbc;

    ProjectsAccountData(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, List<Map<String, Object>>> sections(AccountId account) {
        var rows = jdbc.sql("""
                SELECT p.id, p.public_id, p.name, p.status, p.created_at, p.archived_at, s.name AS plan, p.isk_per_hour,
                    p.isk_per_cubic_meter, p.contract_fee, p.quote_mode, p.margin_percent, p.premium_percent, p.quote_step,
                    p.price_side, p.split_strategy, p.max_job_seconds, f.name AS facility, f.public_id AS facility_id,
                    p.buyer_name, p.note, p.industry_level, p.advanced_industry_level, p.implant_time_percent,
                    r.name AS research_facility, r.public_id AS research_facility_id, p.invents_by_default
                FROM project p LEFT JOIN facility f ON f.id = p.default_facility_id LEFT JOIN plan s ON s.id = p.source_plan_id
                    LEFT JOIN facility r ON r.id = p.research_facility_id
                WHERE p.owner_account_id = :owner ORDER BY p.name, p.id
                """)
                .param("owner", account.value())
                .query((rs, n) -> {
                    var project = rs.getLong("id");
                    var line = new LinkedHashMap<String, Object>();
                    line.put("id", rs.getString("public_id"));
                    line.put("name", rs.getString("name"));
                    line.put("status", rs.getString("status"));
                    line.put("createdAt", time(rs, "created_at"));
                    line.put("archivedAt", time(rs, "archived_at"));
                    line.put("startedFromPlan", rs.getString("plan"));
                    line.put("priceBasis", rs.getString("price_side"));
                    line.put("iskPerHour", rs.getBigDecimal("isk_per_hour"));
                    line.put("iskPerCubicMeter", rs.getBigDecimal("isk_per_cubic_meter"));
                    line.put("contractFee", rs.getBigDecimal("contract_fee"));
                    line.put("quoteMode", rs.getString("quote_mode"));
                    line.put("marginPercent", rs.getBigDecimal("margin_percent"));
                    line.put("premiumPercent", rs.getBigDecimal("premium_percent"));
                    line.put("quoteStep", rs.getBigDecimal("quote_step"));
                    line.put("splitStrategy", rs.getString("split_strategy"));
                    line.put("maxJobSeconds", rs.getObject("max_job_seconds"));
                    line.put("defaultFacility", rs.getString("facility"));
                    line.put("defaultFacilityId", rs.getString("facility_id"));
                    line.put("researchFacility", rs.getString("research_facility"));
                    line.put("researchFacilityId", rs.getString("research_facility_id"));
                    line.put("inventsByDefault", rs.getBoolean("invents_by_default"));
                    line.put("buyerName", rs.getString("buyer_name"));
                    line.put("note", rs.getString("note"));
                    line.put("industry", rs.getInt("industry_level"));
                    line.put("advancedIndustry", rs.getInt("advanced_industry_level"));
                    line.put("implantTimePercent", rs.getBigDecimal("implant_time_percent"));
                    line.put("skills", skills(project));
                    line.put("products", products(project));
                    line.put("boughtParts", boughtParts(project));
                    line.put("items", items(project));
                    line.put("prices", prices(project));
                    line.put("containers", containers(project));
                    return (Map<String, Object>) line;
                }).list();
        return Map.of("projects", rows, "industryJobs", jobs(account), "industryJobReads", jobReads(account));
    }

    private List<Map<String, Object>> skills(long project) {
        return rows(project, """
                SELECT s.skill_type_id AS type_id, t."typeName" AS name, s.level
                FROM project_skill s LEFT JOIN sde."invTypes" t ON t."typeID" = s.skill_type_id
                WHERE s.project_id = :project ORDER BY s.skill_type_id
                """, (rs, n) -> {
            var line = type(rs);
            line.put("level", rs.getInt("level"));
            return line;
        });
    }

    private List<Map<String, Object>> products(long project) {
        return rows(project, """
                SELECT p.type_id, t."typeName" AS name, p.quantity
                FROM project_product p LEFT JOIN sde."invTypes" t ON t."typeID" = p.type_id
                WHERE p.project_id = :project ORDER BY p.type_id
                """, (rs, n) -> {
            var line = type(rs);
            line.put("quantity", rs.getLong("quantity"));
            return line;
        });
    }

    private List<Map<String, Object>> boughtParts(long project) {
        return rows(project, """
                SELECT p.type_id, t."typeName" AS name
                FROM project_bought_part p LEFT JOIN sde."invTypes" t ON t."typeID" = p.type_id
                WHERE p.project_id = :project ORDER BY p.type_id
                """, (rs, n) -> type(rs));
    }

    private List<Map<String, Object>> items(long project) {
        return rows(project, """
                SELECT i.type_id, t."typeName" AS name, i.blueprint_kind, i.me, i.te, i.blueprint_cost_per_run,
                    f.name AS facility, f.public_id AS facility_id, i.split_strategy, i.max_job_seconds, i.decryptor_choice,
                    i.decryptor_type_id, d."typeName" AS decryptor_name
                FROM project_item i LEFT JOIN sde."invTypes" d ON d."typeID" = i.decryptor_type_id LEFT JOIN sde."invTypes" t ON t."typeID" = i.type_id
                    LEFT JOIN facility f ON f.id = i.facility_id
                WHERE i.project_id = :project ORDER BY i.type_id
                """, (rs, n) -> {
            var line = type(rs);
            line.put("blueprint", rs.getString("blueprint_kind"));
            line.put("me", rs.getInt("me"));
            line.put("te", rs.getInt("te"));
            line.put("blueprintCostPerRun", rs.getBigDecimal("blueprint_cost_per_run"));
            line.put("facility", rs.getString("facility"));
            line.put("facilityId", rs.getString("facility_id"));
            line.put("splitStrategy", rs.getString("split_strategy"));
            line.put("maxJobSeconds", rs.getObject("max_job_seconds"));
            line.put("decryptor", rs.getString("decryptor_choice"));
            line.put("decryptorTypeId", rs.getObject("decryptor_type_id"));
            line.put("decryptorName", rs.getString("decryptor_name"));
            return line;
        });
    }

    private List<Map<String, Object>> prices(long project) {
        return rows(project, """
                SELECT p.type_id, t."typeName" AS name, p.source, p.sell, p.buy, p.as_of
                FROM project_price p LEFT JOIN sde."invTypes" t ON t."typeID" = p.type_id
                WHERE p.project_id = :project ORDER BY p.type_id
                """, (rs, n) -> {
            var line = type(rs);
            line.put("source", rs.getString("source"));
            line.put("sell", rs.getBigDecimal("sell"));
            line.put("buy", rs.getBigDecimal("buy"));
            line.put("asOf", time(rs, "as_of"));
            return line;
        });
    }

    private List<Map<String, Object>> containers(long project) {
        return rows(project, """
                SELECT c.eve_corporation_id, c.container_item_id, c.live FROM project_container c
                WHERE c.project_id = :project ORDER BY c.container_item_id
                """, (rs, n) -> {
            var line = new LinkedHashMap<String, Object>();
            line.put("corporationId", rs.getLong("eve_corporation_id"));
            line.put("containerItemId", rs.getLong("container_item_id"));
            line.put("live", rs.getBoolean("live"));
            return line;
        });
    }

    /** Every kept job, those waiting for a decision included, which belong to no project. */
    private List<Map<String, Object>> jobs(AccountId accountId) {
        return jdbc.sql("""
                SELECT j.job_id, j.eve_corporation_id, p.public_id AS project_id, j.assigned_by_user, j.rejected,
                    j.activity_id, j.blueprint_item_id, j.blueprint_type_id, j.product_type_id, j.runs, j.successful_runs,
                    j.status, j.start_date, j.end_date, j.completed_date, j.facility_id, j.output_location_id,
                    j.blueprint_location_id, j.installer_character_id
                FROM project_job j LEFT JOIN project p ON p.id = j.project_id
                WHERE j.owner_account_id = :owner ORDER BY j.job_id
                """).param("owner", accountId.value()).query().listOfRows();
    }

    private List<Map<String, Object>> jobReads(AccountId accountId) {
        return jdbc.sql("""
                SELECT eve_corporation_id, fetched_at, data_at, problem FROM industry_job_fetch
                WHERE owner_account_id = :owner ORDER BY eve_corporation_id
                """).param("owner", accountId.value()).query().listOfRows();
    }

    private List<Map<String, Object>> rows(long project, String sql, RowMapper<Map<String, Object>> mapper) {
        return jdbc.sql(sql).param("project", project).query(mapper).list();
    }

    private static Map<String, Object> type(ResultSet rs) throws SQLException {
        var line = new LinkedHashMap<String, Object>();
        line.put("typeId", rs.getInt("type_id"));
        line.put("name", rs.getString("name"));
        return line;
    }

    private static String time(ResultSet rs, String column) throws SQLException {
        var time = rs.getTimestamp(column);
        return time == null ? null : time.toInstant().toString();
    }
}
