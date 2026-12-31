package com.eveassist.industry.internal.facility.persistence;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.facility.application.FacilityOverview;
import com.eveassist.industry.internal.facility.application.FacilityRepository;
import com.eveassist.industry.internal.facility.application.FacilityValues;
import com.eveassist.industry.internal.facility.domain.FacilityService;
import com.eveassist.industry.internal.facility.domain.FacilityStructure;
import com.eveassist.industry.internal.facility.domain.TypedValues;
import com.eveassist.industry.internal.facility.domain.TaxCategory;
import com.eveassist.sde.IndustryActivity;
import com.eveassist.sde.SecurityBand;
import com.eveassist.sde.TypeId;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Facilities with their cost indices, rigs and taxes. A facility in a solar system takes its indices from
 * {@code system_index}, shared by the account's facilities there; one with no system has its own in
 * {@code facility_index}. The manufacturing index and the Manufacturing tax are in its {@link FacilityTerms}.
 */
@Repository
class JdbcFacilityRepository implements FacilityRepository {

    private static final String COLUMNS = """
            id, public_id, name, structure_type, structure_type_id, structure_material_percent, rig_material_percent, structure_time_percent,
            rig_time_percent, structure_cost_percent, scc_surcharge_percent, updated_at, solar_system_id, security_band,
            structure_bonuses_typed
            """;

    private final JdbcClient jdbc;

    JdbcFacilityRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A facility row before its indices, rigs and taxes are read. */
    private record Row(long id, FacilityId publicId, String name, FacilityStructure type, BigDecimal structureMaterial,
                       BigDecimal rigMaterial, BigDecimal structureTime, BigDecimal rigTime, BigDecimal structureCost,
                       BigDecimal scc, Instant updatedAt, Integer system, SecurityBand band, boolean structureBonusesTyped) {
    }

    /** An index with when it was typed. */
    private record Index(BigDecimal percent, Instant enteredAt) {
    }

    private static Row row(ResultSet rs) throws SQLException {
        var band = rs.getString("security_band");
        return new Row(rs.getLong("id"), new FacilityId(rs.getObject("public_id", UUID.class)), rs.getString("name"),
                structure(rs.getString("structure_type"), rs.getObject("structure_type_id", Integer.class)),
                rs.getBigDecimal("structure_material_percent"), rs.getBigDecimal("rig_material_percent"),
                rs.getBigDecimal("structure_time_percent"), rs.getBigDecimal("rig_time_percent"),
                rs.getBigDecimal("structure_cost_percent"), rs.getBigDecimal("scc_surcharge_percent"),
                rs.getTimestamp("updated_at").toInstant(), rs.getObject("solar_system_id", Integer.class),
                band == null ? null : SecurityBand.valueOf(band.toUpperCase(Locale.ROOT)), rs.getBoolean("structure_bonuses_typed"));
    }

    private static FacilityStructure structure(String key, Integer type) {
        if (type != null) {
            return new FacilityStructure.Upwell(new TypeId(type));
        }
        if (key == null) {
            return null;
        }
        return switch (key) {
            case "npc_station" -> FacilityStructure.NPC_STATION;
            case "upwell_no_bonus" -> FacilityStructure.OTHER_UPWELL;
            default -> throw new IllegalStateException("No structure is called " + key);
        };
    }

    private static String structureKey(FacilityStructure structure) {
        return switch (structure) {
            case null -> null;
            case FacilityStructure.NpcStation ignored -> "npc_station";
            case FacilityStructure.OtherUpwell ignored -> "upwell_no_bonus";
            case FacilityStructure.Upwell ignored -> null;
        };
    }

    private static Integer structureType(FacilityStructure structure) {
        return structure instanceof FacilityStructure.Upwell upwell ? upwell.type().value() : null;
    }

    @Override
    public List<FacilityOverview> list(Viewer viewer) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM facility WHERE owner_account_id = :owner ORDER BY name, public_id")
                .param("owner", viewer.accountId().value())
                .query((rs, n) -> row(rs)).list().stream()
                .map(row -> overview(viewer, row)).toList();
    }

    @Override
    public Optional<FacilityOverview> find(Viewer viewer, FacilityId id) {
        return findRow(viewer, id).map(row -> overview(viewer, row));
    }

    private Optional<Row> findRow(Viewer viewer, FacilityId id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM facility WHERE owner_account_id = :owner AND public_id = :id")
                .param("owner", viewer.accountId().value()).param("id", id.value())
                .query((rs, n) -> row(rs)).optional();
    }

    /** Any activity's index may be missing, manufacturing's too: a job of it there is then a gap. */
    private FacilityOverview overview(Viewer viewer, Row row) {
        var indices = indicesOf(viewer, row);
        var percents = new EnumMap<IndustryActivity, BigDecimal>(IndustryActivity.class);
        var entered = new EnumMap<IndustryActivity, Instant>(IndustryActivity.class);
        indices.forEach((activity, index) -> {
            percents.put(activity, index.percent());
            entered.put(activity, index.enteredAt());
        });
        var typed = new TypedValues(row.structureMaterial(), row.rigMaterial(), row.structureTime(), row.rigTime(),
                row.structureCost(), row.scc());
        return new FacilityOverview(row.publicId(), row.name(), row.type(), typed, row.structureBonusesTyped(), row.updatedAt(),
                entered, row.system(), row.band(), percents, rigsOf(row.id()), taxesOf(row.id()), servicesOf(row.id()));
    }

    private Map<IndustryActivity, Index> indicesOf(Viewer viewer, Row row) {
        var statement = row.system() == null
                ? jdbc.sql("SELECT activity, index_percent, entered_at FROM facility_index WHERE facility_id = :id")
                        .param("id", row.id())
                : jdbc.sql("""
                        SELECT activity, index_percent, entered_at FROM system_index
                        WHERE owner_account_id = :owner AND solar_system_id = :system
                        """).param("owner", viewer.accountId().value()).param("system", row.system());
        var indices = new EnumMap<IndustryActivity, Index>(IndustryActivity.class);
        statement.query((rs, n) -> indices.put(activity(rs.getString("activity")),
                new Index(rs.getBigDecimal("index_percent"), rs.getTimestamp("entered_at").toInstant()))).list();
        return indices;
    }

    private Map<TaxCategory, BigDecimal> taxesOf(long facility) {
        var taxes = new EnumMap<TaxCategory, BigDecimal>(TaxCategory.class);
        jdbc.sql("SELECT category, tax_percent FROM facility_tax WHERE facility_id = :id").param("id", facility)
                .query((rs, n) -> taxes.put(TaxCategory.ofKey(rs.getString("category")).orElseThrow(),
                        rs.getBigDecimal("tax_percent"))).list();
        return taxes;
    }

    private java.util.Set<FacilityService> servicesOf(long facility) {
        var services = java.util.EnumSet.noneOf(FacilityService.class);
        jdbc.sql("SELECT service FROM facility_service WHERE facility_id = :id").param("id", facility)
                .query((rs, n) -> services.add(FacilityService.ofKey(rs.getString("service")).orElseThrow())).list();
        return services;
    }

    private List<TypeId> rigsOf(long facility) {
        return jdbc.sql("SELECT rig_type_id FROM facility_rig WHERE facility_id = :id ORDER BY slot").param("id", facility)
                .query((rs, n) -> new TypeId(rs.getInt("rig_type_id"))).list();
    }

    private static IndustryActivity activity(String esiName) {
        for (var activity : IndustryActivity.values()) {
            if (activity.esiName().equals(esiName)) {
                return activity;
            }
        }
        throw new IllegalStateException("No activity is called " + esiName);
    }

    @Override
    public Map<IndustryActivity, BigDecimal> systemIndices(Viewer viewer, int solarSystem) {
        var indices = new EnumMap<IndustryActivity, BigDecimal>(IndustryActivity.class);
        jdbc.sql("""
                SELECT activity, index_percent FROM system_index WHERE owner_account_id = :owner AND solar_system_id = :system
                """).param("owner", viewer.accountId().value()).param("system", solarSystem)
                .query((rs, n) -> indices.put(activity(rs.getString("activity")), rs.getBigDecimal("index_percent"))).list();
        return indices;
    }

    @Override
    public boolean setLocation(Viewer viewer, FacilityId id, long locationId) {
        return jdbc.sql("UPDATE facility SET location_id = :location WHERE public_id = :id AND owner_account_id = :owner")
                .param("location", locationId).param("id", id.value()).param("owner", viewer.accountId().value())
                .update() > 0;
    }

    @Override
    public java.util.Set<FacilityId> at(Viewer viewer, long locationId) {
        return java.util.Set.copyOf(jdbc.sql("""
                SELECT public_id FROM facility WHERE owner_account_id = :owner AND location_id = :location
                """)
                .param("owner", viewer.accountId().value()).param("location", locationId)
                .query((rs, n) -> new FacilityId(rs.getObject("public_id", UUID.class)))
                .list());
    }

    @Override
    public Map<FacilityId, Integer> draftProjectsUsing(Viewer viewer) {
        Map<FacilityId, Integer> usage = new HashMap<>();
        jdbc.sql("""
                SELECT f.public_id, (
                    SELECT count(*) FROM project p
                    WHERE p.owner_account_id = f.owner_account_id AND p.status = 'draft'
                      AND (p.default_facility_id = f.id OR p.research_facility_id = f.id
                           OR EXISTS (SELECT 1 FROM project_item i WHERE i.project_id = p.id AND i.facility_id = f.id))) AS drafts
                FROM facility f WHERE f.owner_account_id = :owner
                """)
                .param("owner", viewer.accountId().value())
                .query((rs, n) -> usage.put(new FacilityId(rs.getObject("public_id", UUID.class)), rs.getInt("drafts")))
                .list();
        return usage;
    }

    @Override
    public FacilityId insert(Viewer viewer, FacilityValues values) {
        var id = UUID.randomUUID();
        var terms = values.typed();
        long key = jdbc.sql("""
                INSERT INTO facility (public_id, owner_account_id, name, structure_type, structure_type_id, structure_material_percent,
                    rig_material_percent, structure_time_percent, rig_time_percent, structure_cost_percent, scc_surcharge_percent,
                    solar_system_id, security_band, structure_bonuses_typed)
                VALUES (:id, :owner, :name, :type, :typeId, :sm, :rm, :st, :rt, :sc, :scc, :system, :band, :typed)
                RETURNING id
                """)
                .param("id", id).param("owner", viewer.accountId().value()).param("name", values.name())
                .param("type", structureKey(values.structure()), Types.VARCHAR)
                .param("typeId", structureType(values.structure()), Types.INTEGER)
                .param("sm", terms.structureMaterialPercent()).param("rm", terms.rigMaterialPercent())
                .param("st", terms.structureTimePercent()).param("rt", terms.rigTimePercent())
                .param("sc", terms.structureCostPercent()).param("scc", terms.sccSurchargePercent())
                .param("system", values.solarSystemId(), Types.INTEGER).param("band", band(values), Types.VARCHAR)
                .param("typed", values.structureBonusesTyped())
                .query(Long.class).single();
        writeDetails(viewer, key, values);
        return new FacilityId(id);
    }

    @Override
    public boolean update(Viewer viewer, FacilityId id, FacilityValues values) {
        var before = findRow(viewer, id);
        if (before.isEmpty()) {
            return false;
        }
        var key = before.get().id();
        boolean changed = !same(overview(viewer, before.get()).values(), values);
        var terms = values.typed();
        jdbc.sql("""
                UPDATE facility SET name = :name, structure_type = CAST(:type AS text), structure_type_id = CAST(:typeId AS integer),
                    structure_material_percent = :sm,
                    rig_material_percent = :rm, structure_time_percent = :st, rig_time_percent = :rt, structure_cost_percent = :sc,
                    scc_surcharge_percent = :scc, solar_system_id = :system, security_band = CAST(:band AS text),
                    structure_bonuses_typed = :typed,
                    updated_at = CASE WHEN :changed THEN now() ELSE updated_at END
                WHERE id = :key
                """)
                .param("key", key).param("name", values.name())
                .param("type", structureKey(values.structure()), Types.VARCHAR)
                .param("typeId", structureType(values.structure()), Types.INTEGER)
                .param("sm", terms.structureMaterialPercent()).param("rm", terms.rigMaterialPercent())
                .param("st", terms.structureTimePercent()).param("rt", terms.rigTimePercent())
                .param("sc", terms.structureCostPercent()).param("scc", terms.sccSurchargePercent())
                .param("system", values.solarSystemId(), Types.INTEGER).param("band", band(values), Types.VARCHAR)
                .param("changed", changed).param("typed", values.structureBonusesTyped())
                .update();
        writeDetails(viewer, key, values);
        return true;
    }

    /**
     * The indices, rigs and taxes. With a system the indices are the system's: those given replace the system's, and when
     * one of them changes, every facility of the account in the system is marked as changed, since its costing may be out
     * of date. Without one they are the facility's own and replace what it had.
     */
    private void writeDetails(Viewer viewer, long facility, FacilityValues values) {
        var indices = new EnumMap<IndustryActivity, BigDecimal>(IndustryActivity.class);
        indices.putAll(values.indices());
        if (values.solarSystemId() == null) {
            jdbc.sql("DELETE FROM facility_index WHERE facility_id = :id AND NOT (activity = ANY (:kept))")
                    .param("id", facility).param("kept", indices.keySet().stream().map(IndustryActivity::esiName).toArray(String[]::new))
                    .update();
            indices.forEach((activity, percent) -> jdbc.sql("""
                    INSERT INTO facility_index (facility_id, activity, index_percent) VALUES (:id, :activity, :percent)
                    ON CONFLICT (facility_id, activity) DO UPDATE SET index_percent = excluded.index_percent,
                        entered_at = CASE WHEN facility_index.index_percent IS DISTINCT FROM excluded.index_percent
                            THEN now() ELSE facility_index.entered_at END
                    """).param("id", facility).param("activity", activity.esiName()).param("percent", percent).update());
        } else {
            jdbc.sql("DELETE FROM facility_index WHERE facility_id = :id").param("id", facility).update();
            boolean systemChanged = false;
            for (var entry : indices.entrySet()) {
                systemChanged |= jdbc.sql("""
                        INSERT INTO system_index (owner_account_id, solar_system_id, activity, index_percent)
                        VALUES (:owner, :system, :activity, :percent)
                        ON CONFLICT (owner_account_id, solar_system_id, activity) DO UPDATE SET index_percent = excluded.index_percent,
                            entered_at = now()
                        WHERE system_index.index_percent IS DISTINCT FROM excluded.index_percent
                        """).param("owner", viewer.accountId().value()).param("system", values.solarSystemId())
                        .param("activity", entry.getKey().esiName()).param("percent", entry.getValue()).update() > 0;
            }
            if (systemChanged) {
                jdbc.sql("""
                        UPDATE facility SET updated_at = now() WHERE owner_account_id = :owner AND solar_system_id = :system
                        """).param("owner", viewer.accountId().value()).param("system", values.solarSystemId()).update();
            }
        }
        jdbc.sql("DELETE FROM facility_service WHERE facility_id = :id").param("id", facility).update();
        for (var service : values.services()) {
            jdbc.sql("INSERT INTO facility_service (facility_id, service) VALUES (:id, :service)")
                    .param("id", facility).param("service", service.key()).update();
        }
        jdbc.sql("DELETE FROM facility_rig WHERE facility_id = :id").param("id", facility).update();
        for (int slot = 0; slot < values.rigs().size(); slot++) {
            jdbc.sql("INSERT INTO facility_rig (facility_id, slot, rig_type_id) VALUES (:id, :slot, :rig)")
                    .param("id", facility).param("slot", slot + 1).param("rig", values.rigs().get(slot).value()).update();
        }
        jdbc.sql("DELETE FROM facility_tax WHERE facility_id = :id").param("id", facility).update();
        var taxes = new EnumMap<TaxCategory, BigDecimal>(TaxCategory.class);
        taxes.putAll(values.taxes());
        taxes.forEach((category, percent) -> {
            if (percent.signum() != 0) {
                jdbc.sql("INSERT INTO facility_tax (facility_id, category, tax_percent) VALUES (:id, :category, :percent)")
                        .param("id", facility).param("category", category.key()).param("percent", percent).update();
            }
        });
    }

    private static String band(FacilityValues values) {
        return values.securityBand() == null ? null : values.securityBand().name().toLowerCase(Locale.ROOT);
    }

    /** Equal values, a percent compared by its value: 2.16 as typed is 2.160000 as stored. A tax of 0 is no tax. */
    private static boolean same(FacilityValues one, FacilityValues other) {
        return one.name().equals(other.name()) && Objects.equals(one.structure(), other.structure())
                && one.services().equals(other.services())
                && sameTyped(one.typed(), other.typed()) && one.structureBonusesTyped() == other.structureBonusesTyped()
                && Objects.equals(one.solarSystemId(), other.solarSystemId())
                && one.securityBand() == other.securityBand() && one.rigs().equals(other.rigs())
                && samePercents(one.indices(), other.indices()) && samePercents(nonZero(one.taxes()), nonZero(other.taxes()));
    }

    private static boolean sameTyped(TypedValues one, TypedValues other) {
        var a = List.of(one.structureMaterialPercent(), one.rigMaterialPercent(), one.structureTimePercent(), one.rigTimePercent(),
                one.structureCostPercent(), one.sccSurchargePercent());
        var b = List.of(other.structureMaterialPercent(), other.rigMaterialPercent(), other.structureTimePercent(),
                other.rigTimePercent(), other.structureCostPercent(), other.sccSurchargePercent());
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i).compareTo(b.get(i)) != 0) {
                return false;
            }
        }
        return true;
    }

    private static <K> boolean samePercents(Map<K, BigDecimal> one, Map<K, BigDecimal> other) {
        return one.keySet().equals(other.keySet())
                && one.entrySet().stream().allMatch(entry -> entry.getValue().compareTo(other.get(entry.getKey())) == 0);
    }

    private static <K> Map<K, BigDecimal> nonZero(Map<K, BigDecimal> taxes) {
        var kept = new HashMap<K, BigDecimal>();
        taxes.forEach((key, percent) -> {
            if (percent.signum() != 0) {
                kept.put(key, percent);
            }
        });
        return kept;
    }

    @Override
    public Optional<Integer> delete(Viewer viewer, FacilityId id) {
        // the version first: the foreign keys clear the references when the facility goes, and then there is nothing left to find the projects by
        var bumped = jdbc.sql("""
                UPDATE project SET version = version + 1
                WHERE owner_account_id = :owner AND status = 'draft'
                  AND (default_facility_id = (SELECT id FROM facility WHERE public_id = :id AND owner_account_id = :owner)
                       OR research_facility_id = (SELECT id FROM facility WHERE public_id = :id AND owner_account_id = :owner)
                       OR id IN (SELECT i.project_id FROM project_item i
                                 WHERE i.facility_id = (SELECT id FROM facility WHERE public_id = :id AND owner_account_id = :owner)))
                """)
                .param("owner", viewer.accountId().value()).param("id", id.value()).update();
        var deleted = jdbc.sql("DELETE FROM facility WHERE public_id = :id AND owner_account_id = :owner")
                .param("owner", viewer.accountId().value()).param("id", id.value()).update();
        return deleted > 0 ? Optional.of(bumped) : Optional.empty();
    }
}
