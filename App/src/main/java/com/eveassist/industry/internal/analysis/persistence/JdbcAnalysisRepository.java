package com.eveassist.industry.internal.analysis.persistence;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.AnalysisId;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.analysis.application.AnalysisBreakdownV1;
import com.eveassist.industry.internal.analysis.application.AnalysisOverview;
import com.eveassist.industry.internal.analysis.application.AnalysisRepository;
import com.eveassist.industry.internal.analysis.application.ItemMark;
import com.eveassist.industry.internal.analysis.application.AnalysisResultItem;
import com.eveassist.industry.internal.analysis.application.AnalysisRow;
import com.eveassist.industry.internal.analysis.application.RunInfo;
import com.eveassist.industry.internal.analysis.domain.Analysis;
import com.eveassist.industry.internal.analysis.domain.AnalysisSettings;
import com.eveassist.industry.internal.analysis.domain.Fees;
import com.eveassist.industry.internal.analysis.domain.ResultFilters;
import com.eveassist.industry.internal.analysis.domain.SellingBasis;
import com.eveassist.industry.internal.costing.domain.PartsMode;
import com.eveassist.industry.internal.project.domain.PriceSide;
import com.eveassist.industry.internal.project.domain.ProjectBuilder;
import com.eveassist.sde.TypeId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcAnalysisRepository implements AnalysisRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String SELECT = """
            SELECT a.id, a.public_id, a.name, a.version, f.public_id AS facility, r.public_id AS research_facility,
                a.ran_with_research_facility, a.industry_level, a.advanced_industry_level,
                a.implant_time_percent, a.isk_per_cubic_meter, a.material_price_side, a.parts_mode, a.selling_basis,
                a.broker_fee_percent, a.sales_tax_percent, a.flat_fee, a.ran_at, a.ran_version, a.ran_sde_version, a.ran_with_facility,
                a.prices_as_of, a.min_days_traded, a.min_isk_per_day, a.show_unobtainable, a.include_no_margin,
                a.filter_name, a.filter_groups, a.filter_tech_levels, a.filter_only_invented, a.filter_hide_no_figure,
                a.filter_only_marked,
                EXISTS (SELECT 1 FROM facility changed WHERE changed.id IN (a.facility_id, a.research_facility_id)
                    AND changed.updated_at > a.ran_at) AS facility_changed
            FROM analysis a LEFT JOIN facility f ON f.id = a.facility_id LEFT JOIN facility r ON r.id = a.research_facility_id
            WHERE a.owner_account_id = :owner
            """;
    /** The viewer's own analysis by its public id, for use inside other statements. */
    private static final String OWN = "(SELECT id FROM analysis WHERE public_id = :id AND owner_account_id = :owner)";
    private static final String FACILITY_ID =
            "(SELECT id FROM facility WHERE public_id = CAST(:facility AS uuid) AND owner_account_id = :owner)";
    private static final String RESEARCH_FACILITY_ID =
            "(SELECT id FROM facility WHERE public_id = CAST(:research AS uuid) AND owner_account_id = :owner)";

    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    JdbcAnalysisRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AnalysisOverview> list(Viewer viewer) {
        return jdbc.sql(SELECT + " ORDER BY a.name, a.id").param("owner", viewer.accountId().value())
                .query((rs, n) -> overview(rs)).list();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AnalysisOverview> find(Viewer viewer, AnalysisId id) {
        return jdbc.sql(SELECT + " AND a.public_id = :id")
                .param("owner", viewer.accountId().value()).param("id", id.value())
                .query((rs, n) -> overview(rs)).optional();
    }

    private AnalysisOverview overview(ResultSet rs) throws SQLException {
        var row = rs.getLong("id");
        var skills = new HashMap<TypeId, Integer>();
        jdbc.sql("SELECT skill_type_id, level FROM analysis_skill WHERE analysis_id = :analysis").param("analysis", row)
                .query(skill -> {
                    skills.put(new TypeId(skill.getInt("skill_type_id")), skill.getInt("level"));
                });
        var branches = new HashSet<>(jdbc.sql("SELECT market_group_id FROM analysis_branch WHERE analysis_id = :analysis")
                .param("analysis", row).query(Integer.class).list());
        var facility = rs.getObject("facility", UUID.class);
        var research = rs.getObject("research_facility", UUID.class);
        var settings = new AnalysisSettings(facility == null ? null : new FacilityId(facility),
                research == null ? null : new FacilityId(research),
                new ProjectBuilder(rs.getInt("industry_level"), rs.getInt("advanced_industry_level"),
                        rs.getBigDecimal("implant_time_percent"), skills),
                rs.getBigDecimal("isk_per_cubic_meter"), PriceSide.valueOf(upper(rs.getString("material_price_side"))),
                PartsMode.valueOf(upper(rs.getString("parts_mode"))), SellingBasis.valueOf(upper(rs.getString("selling_basis"))),
                new Fees(rs.getBigDecimal("sales_tax_percent"), rs.getBigDecimal("broker_fee_percent"),
                        rs.getBigDecimal("flat_fee")));
        var ranAt = rs.getTimestamp("ran_at");
        var run = ranAt == null ? null : new RunInfo(ranAt.toInstant(), rs.getLong("ran_version"),
                rs.getString("ran_sde_version"), rs.getBoolean("ran_with_facility"), rs.getBoolean("ran_with_research_facility"),
                rs.getTimestamp("prices_as_of").toInstant());
        return new AnalysisOverview(new Analysis(new AnalysisId(rs.getObject("public_id", UUID.class)), rs.getString("name"),
                rs.getLong("version"), settings, branches,
                filters(rs)), run, rs.getBoolean("facility_changed"));
    }

    private static ResultFilters filters(ResultSet rs) throws SQLException {
        var groups = java.util.Arrays.stream((Integer[]) rs.getArray("filter_groups").getArray()).collect(java.util.stream.Collectors.toSet());
        var levels = java.util.Arrays.stream((String[]) rs.getArray("filter_tech_levels").getArray())
                .map(level -> com.eveassist.sde.TechLevel.valueOf(upper(level))).collect(java.util.stream.Collectors.toSet());
        return new ResultFilters(rs.getInt("min_days_traded"), rs.getBigDecimal("min_isk_per_day"), rs.getBoolean("show_unobtainable"),
                rs.getBoolean("include_no_margin"), rs.getString("filter_name"), groups, levels, rs.getBoolean("filter_only_invented"),
                rs.getBoolean("filter_hide_no_figure"), rs.getBoolean("filter_only_marked"));
    }

    @Override
    @Transactional
    public AnalysisId insert(Viewer viewer, String name, AnalysisSettings settings, Set<Integer> branches) {
        var id = UUID.randomUUID();
        var row = bind(jdbc.sql("""
                INSERT INTO analysis (public_id, owner_account_id, name, facility_id, research_facility_id, industry_level,
                    advanced_industry_level, implant_time_percent, isk_per_cubic_meter, material_price_side, parts_mode, selling_basis,
                    broker_fee_percent, sales_tax_percent, flat_fee)
                VALUES (:id, :owner, :name, %s, %s, :industry, :advanced, :implant, :hauling, :side, :parts, :selling, :broker, :tax, :flat)
                RETURNING id
                """.formatted(FACILITY_ID, RESEARCH_FACILITY_ID)), settings)
                .param("id", id).param("owner", viewer.accountId().value()).param("name", name)
                .query(Long.class).single();
        storeChoices(row, settings, branches);
        return new AnalysisId(id);
    }

    @Override
    public boolean rename(Viewer viewer, AnalysisId id, String name) {
        return jdbc.sql("UPDATE analysis SET name = :name WHERE public_id = :id AND owner_account_id = :owner")
                .param("name", name).param("id", id.value()).param("owner", viewer.accountId().value()).update() > 0;
    }

    @Override
    @Transactional
    public boolean configure(Viewer viewer, AnalysisId id, long expectedVersion, AnalysisSettings settings, Set<Integer> branches) {
        var row = bind(jdbc.sql("""
                UPDATE analysis SET version = version + 1, facility_id = %s, research_facility_id = %s, industry_level = :industry,
                    advanced_industry_level = :advanced, implant_time_percent = :implant, isk_per_cubic_meter = :hauling,
                    material_price_side = :side, parts_mode = :parts, selling_basis = :selling, broker_fee_percent = :broker,
                    sales_tax_percent = :tax, flat_fee = :flat
                WHERE public_id = :id AND owner_account_id = :owner AND version = :version
                RETURNING id
                """.formatted(FACILITY_ID, RESEARCH_FACILITY_ID)), settings)
                .param("id", id.value()).param("owner", viewer.accountId().value()).param("version", expectedVersion)
                .query(Long.class).optional();
        row.ifPresent(analysis -> {
            jdbc.sql("DELETE FROM analysis_skill WHERE analysis_id = :analysis").param("analysis", analysis).update();
            jdbc.sql("DELETE FROM analysis_branch WHERE analysis_id = :analysis").param("analysis", analysis).update();
            storeChoices(analysis, settings, branches);
        });
        return row.isPresent();
    }

    private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec statement, AnalysisSettings settings) {
        var builder = settings.builder();
        return statement
                .param("facility", settings.facility() == null ? null : settings.facility().value().toString(), Types.VARCHAR)
                .param("research", settings.researchFacility() == null ? null : settings.researchFacility().value().toString(),
                        Types.VARCHAR)
                .param("industry", builder.industry()).param("advanced", builder.advancedIndustry())
                .param("implant", builder.implantTimePercent()).param("hauling", settings.haulingPerCubicMeter())
                .param("side", lower(settings.materialPrice())).param("parts", lower(settings.parts()))
                .param("selling", lower(settings.selling())).param("broker", settings.fees().brokerFeePercent())
                .param("tax", settings.fees().salesTaxPercent()).param("flat", settings.fees().flatFee());
    }

    private void storeChoices(long analysis, AnalysisSettings settings, Set<Integer> branches) {
        settings.builder().skillLevels().forEach((skill, level) ->
                jdbc.sql("INSERT INTO analysis_skill (analysis_id, skill_type_id, level) VALUES (:analysis, :skill, :level)")
                        .param("analysis", analysis).param("skill", skill.value()).param("level", level).update());
        branches.forEach(branch ->
                jdbc.sql("INSERT INTO analysis_branch (analysis_id, market_group_id) VALUES (:analysis, :branch)")
                        .param("analysis", analysis).param("branch", branch).update());
    }

    @Override
    public boolean filter(Viewer viewer, AnalysisId id, ResultFilters filters) {
        return jdbc.sql("""
                UPDATE analysis SET min_days_traded = :days, min_isk_per_day = :isk, show_unobtainable = :unobtainable,
                    include_no_margin = :noMargin, filter_name = :name, filter_groups = :groups, filter_tech_levels = :levels,
                    filter_only_invented = :invented, filter_hide_no_figure = :noFigure, filter_only_marked = :marked
                WHERE public_id = :id AND owner_account_id = :owner
                """)
                .param("days", filters.minDaysTraded()).param("isk", filters.minIskPerDay())
                .param("unobtainable", filters.showUnobtainable()).param("noMargin", filters.includeNoMargin())
                .param("name", filters.name()).param("groups", filters.groups().stream().sorted().toArray(Integer[]::new))
                .param("levels", filters.techLevels().stream().sorted().map(level -> level.name().toLowerCase(java.util.Locale.ROOT)).toArray(String[]::new))
                .param("invented", filters.onlyInvented()).param("noFigure", filters.hideNoFigure())
                .param("marked", filters.onlyMarked())
                .param("id", id.value()).param("owner", viewer.accountId().value()).update() > 0;
    }

    @Override
    public boolean mark(Viewer viewer, AnalysisId id, int typeId, java.time.Instant at) {
        // the margin it has in the stored result; an item that is not in the viewer's result is not marked
        var marked = jdbc.sql("""
                INSERT INTO analysis_mark (analysis_id, type_id, marked_at, margin_when_marked)
                SELECT r.analysis_id, r.type_id, :at, r.margin_percent FROM analysis_result r
                WHERE r.analysis_id = %s AND r.type_id = :type
                ON CONFLICT (analysis_id, type_id) DO NOTHING
                """.formatted(OWN))
                .param("at", Timestamp.from(at)).param("type", typeId)
                .param("id", id.value()).param("owner", viewer.accountId().value()).update();
        return marked > 0 || jdbc.sql("SELECT EXISTS (SELECT 1 FROM analysis_mark WHERE analysis_id = " + OWN + " AND type_id = :type)")
                .param("type", typeId).param("id", id.value()).param("owner", viewer.accountId().value()).query(Boolean.class).single();
    }

    @Override
    public boolean unmark(Viewer viewer, AnalysisId id, int typeId) {
        jdbc.sql("DELETE FROM analysis_mark WHERE analysis_id = " + OWN + " AND type_id = :type")
                .param("type", typeId).param("id", id.value()).param("owner", viewer.accountId().value()).update();
        return jdbc.sql("SELECT EXISTS " + OWN).param("id", id.value()).param("owner", viewer.accountId().value())
                .query(Boolean.class).single();
    }

    @Override
    public java.util.Map<Integer, ItemMark> marks(Viewer viewer, AnalysisId id) {
        var marks = new java.util.HashMap<Integer, ItemMark>();
        jdbc.sql("SELECT type_id, marked_at, margin_when_marked FROM analysis_mark WHERE analysis_id = " + OWN)
                .param("id", id.value()).param("owner", viewer.accountId().value())
                .query(rs -> {
                    marks.put(rs.getInt("type_id"), new ItemMark(rs.getInt("type_id"), rs.getTimestamp("marked_at").toInstant(),
                            rs.getBigDecimal("margin_when_marked")));
                });
        return marks;
    }

    @Override
    public boolean delete(Viewer viewer, AnalysisId id) {
        return jdbc.sql("DELETE FROM analysis WHERE public_id = :id AND owner_account_id = :owner")
                .param("id", id.value()).param("owner", viewer.accountId().value()).update() > 0;
    }

    @Override
    @Transactional
    public boolean saveResult(Viewer viewer, AnalysisId id, RunInfo run, List<AnalysisResultItem> items) {
        // the update locks the analysis, so two results are never written into each other
        var row = jdbc.sql("""
                UPDATE analysis SET ran_at = :ranAt, ran_version = :version, ran_sde_version = :sde,
                    ran_with_facility = :withFacility, ran_with_research_facility = :withResearch, prices_as_of = :pricesAsOf
                WHERE public_id = :id AND owner_account_id = :owner AND version = :version
                RETURNING id
                """)
                .param("ranAt", Timestamp.from(run.ranAt())).param("version", run.version()).param("sde", run.sdeVersion())
                .param("withFacility", run.withFacility()).param("withResearch", run.withResearchFacility())
                .param("pricesAsOf", Timestamp.from(run.pricesAsOf()))
                .param("id", id.value()).param("owner", viewer.accountId().value())
                .query(Long.class).optional();
        if (row.isEmpty()) {
            return false;
        }
        long analysis = row.get();
        jdbc.sql("DELETE FROM analysis_result WHERE analysis_id = :analysis").param("analysis", analysis).update();
        batch.batchUpdate("""
                INSERT INTO analysis_result (analysis_id, type_id, name, runs, units, sale_price, cost_per_unit, profit_per_unit,
                    margin_percent, build_seconds, warnings, document_format_version, breakdown, days_traded, units_per_day,
                    isk_per_day, unobtainable, invention_seconds)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, CAST(? AS jsonb), ?, ?, ?, ?, ?)
                """, items, 500, (statement, item) -> {
            var line = item.row();
            statement.setLong(1, analysis);
            statement.setInt(2, line.typeId());
            statement.setString(3, line.name());
            statement.setInt(4, line.runs());
            statement.setLong(5, line.units());
            statement.setBigDecimal(6, line.salePrice());
            statement.setBigDecimal(7, line.costPerUnit());
            statement.setBigDecimal(8, line.profitPerUnit());
            statement.setBigDecimal(9, line.marginPercent());
            statement.setLong(10, line.seconds());
            statement.setString(11, JSON.writeValueAsString(line.warnings()));
            statement.setInt(12, AnalysisBreakdownV1.VERSION);
            statement.setString(13, JSON.writeValueAsString(item.breakdown()));
            var traded = line.traded();
            statement.setObject(14, traded == null ? null : traded.days(), Types.SMALLINT);
            statement.setBigDecimal(15, traded == null ? null : traded.unitsPerDay());
            statement.setBigDecimal(16, traded == null ? null : traded.iskPerDay());
            statement.setBoolean(17, line.unobtainable());
            statement.setObject(18, line.inventionSeconds(), Types.BIGINT);
        });
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AnalysisRow> rows(Viewer viewer, AnalysisId id) {
        return jdbc.sql("""
                SELECT type_id, name, runs, units, sale_price, cost_per_unit, profit_per_unit, margin_percent, build_seconds,
                    warnings, days_traded, units_per_day, isk_per_day, unobtainable, invention_seconds
                FROM analysis_result WHERE analysis_id = %s
                ORDER BY margin_percent DESC NULLS LAST, name, type_id
                """.formatted(OWN))
                .param("id", id.value()).param("owner", viewer.accountId().value())
                .query((rs, n) -> new AnalysisRow(rs.getInt("type_id"), rs.getString("name"), rs.getInt("runs"),
                        rs.getLong("units"), rs.getBigDecimal("sale_price"), rs.getBigDecimal("cost_per_unit"),
                        rs.getBigDecimal("profit_per_unit"), rs.getBigDecimal("margin_percent"), rs.getLong("build_seconds"),
                        rs.getObject("days_traded") == null ? null : new AnalysisRow.Traded(rs.getInt("days_traded"),
                                rs.getBigDecimal("units_per_day"), rs.getBigDecimal("isk_per_day")),
                        rs.getBoolean("unobtainable"),
                        JSON.readValue(rs.getString("warnings"), new TypeReference<List<AnalysisRow.Warning>>() { }),
                        rs.getObject("invention_seconds", Long.class)))
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AnalysisBreakdownV1> breakdown(Viewer viewer, AnalysisId id, int typeId) {
        // the one version there is. A second version reads the column before it parses the document
        return jdbc.sql("""
                SELECT breakdown FROM analysis_result
                WHERE analysis_id = %s AND type_id = :type AND document_format_version = :format
                """.formatted(OWN))
                .param("id", id.value()).param("owner", viewer.accountId().value()).param("type", typeId)
                .param("format", AnalysisBreakdownV1.VERSION)
                .query((rs, n) -> JSON.readValue(rs.getString("breakdown"), AnalysisBreakdownV1.class))
                .optional();
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static String upper(String value) {
        return value.toUpperCase(Locale.ROOT);
    }
}
