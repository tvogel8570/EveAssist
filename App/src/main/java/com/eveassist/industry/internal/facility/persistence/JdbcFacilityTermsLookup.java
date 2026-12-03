package com.eveassist.industry.internal.facility.persistence;

import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import com.eveassist.industry.internal.costing.domain.FacilityTerms;
import com.eveassist.industry.internal.facility.application.FacilityTermsLookup;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * A facility's manufacturing terms: its own manufacturing cost index when it has no system, the system's when it has one,
 * and its Manufacturing tax (none when it has none). Terms for the other activities come with step 3c.
 */
@Repository
class JdbcFacilityTermsLookup implements FacilityTermsLookup {

    private final JdbcClient jdbc;

    JdbcFacilityTermsLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<FacilityTerms> termsOf(Viewer viewer, FacilityId id) {
        return jdbc.sql("""
                SELECT f.public_id, f.structure_material_percent, f.rig_material_percent, f.structure_time_percent,
                    f.rig_time_percent, f.structure_cost_percent, f.scc_surcharge_percent,
                    coalesce(own.index_percent, sys.index_percent) AS index_percent, coalesce(tax.tax_percent, 0) AS tax_percent
                FROM facility f
                LEFT JOIN facility_index own ON own.facility_id = f.id AND own.activity = 'manufacturing'
                    AND f.solar_system_id IS NULL
                LEFT JOIN system_index sys ON sys.owner_account_id = f.owner_account_id AND sys.solar_system_id = f.solar_system_id
                    AND sys.activity = 'manufacturing'
                LEFT JOIN facility_tax tax ON tax.facility_id = f.id AND tax.category = 'manufacturing'
                WHERE f.public_id = :id AND f.owner_account_id = :owner
                """)
                .param("id", id.value())
                .param("owner", viewer.accountId().value())
                .query((rs, n) -> {
                    var index = rs.getBigDecimal("index_percent");
                    // every facility has one until step 3d lets it be left out (see JdbcFacilityRepository)
                    if (index == null) {
                        throw new IllegalStateException("Facility " + rs.getString("public_id") + " has no manufacturing cost index");
                    }
                    return new FacilityTerms(
                            rs.getBigDecimal("structure_material_percent"), rs.getBigDecimal("rig_material_percent"),
                            rs.getBigDecimal("structure_time_percent"), rs.getBigDecimal("rig_time_percent"),
                            rs.getBigDecimal("structure_cost_percent"), index, rs.getBigDecimal("tax_percent"),
                            rs.getBigDecimal("scc_surcharge_percent"));
                })
                .optional();
    }
}
