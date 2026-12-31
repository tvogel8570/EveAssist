package com.eveassist.inventory.internal;

import com.eveassist.characters.Feature;
import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.Viewer;
import com.eveassist.inventory.CorporationStock;
import com.eveassist.inventory.StockContainer;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** {@link CorporationStock} from the stored corporation assets. */
@Component
class JdbcCorporationStock implements CorporationStock {

    private final JdbcClient jdbc;
    private final LinkedCharacters linked;
    private final SdeService sde;

    JdbcCorporationStock(JdbcClient jdbc, LinkedCharacters linked, SdeService sde) {
        this.jdbc = jdbc;
        this.linked = linked;
        this.sde = sde;
    }

    @Override
    public List<StockContainer> containers(Viewer viewer) {
        if (!linked.featuresOn(viewer).contains(Feature.CORPORATION_ASSETS)) {
            return List.of();
        }
        // a structure's name learned by any of the account's characters serves all of them, and no one else
        var characters = linked.of(viewer).stream().map(LinkedCharacter::id).toArray(UUID[]::new);
        var types = sde.containerTypes().stream().map(TypeId::value).toArray(Integer[]::new);
        return jdbc.sql("""
                SELECT c.eve_corporation_id, c.name AS corporation, a.item_id, a.type_id, t."typeName" AS type_name,
                    a.name, a.root_location_id, COALESCE(st."stationName", sy."solarSystemName", cs.name) AS place,
                    COALESCE(st."solarSystemID", sy."solarSystemID", cs.solar_system_id) AS system, a.division,
                    d.name AS division_name, f.data_at
                FROM corporation c
                JOIN corporation_asset a ON a.corporation_id = c.public_id
                JOIN sde."invTypes" t ON t."typeID" = a.type_id
                LEFT JOIN sde."staStations" st ON st."stationID" = a.root_location_id
                LEFT JOIN sde."mapSolarSystems" sy ON sy."solarSystemID" = a.root_location_id
                LEFT JOIN LATERAL (
                    SELECT k.name, k.solar_system_id FROM character_structure k
                    WHERE k.character_id = ANY(:characters) AND k.structure_id = a.root_location_id
                      AND k.status = 'FOUND'
                    ORDER BY k.asked_at DESC LIMIT 1) cs ON true
                LEFT JOIN corporation_division d ON d.corporation_id = c.public_id AND d.division = a.division
                LEFT JOIN corporation_fetch f ON f.corporation_id = c.public_id AND f.kind = 'ASSETS'
                WHERE c.owner_account_id = :owner AND a.is_singleton AND a.type_id = ANY(:types)
                ORDER BY c.name, place NULLS LAST, a.name NULLS LAST, a.item_id
                """)
                .param("owner", viewer.accountId().value()).param("characters", characters).param("types", types)
                .query((rs, row) -> container(rs))
                .list();
    }

    private static StockContainer container(ResultSet rs) throws SQLException {
        Timestamp dataAt = rs.getTimestamp("data_at");
        return new StockContainer(rs.getLong("eve_corporation_id"), rs.getString("corporation"), rs.getLong("item_id"),
                rs.getInt("type_id"), rs.getString("type_name"), rs.getString("name"), rs.getLong("root_location_id"),
                rs.getString("place"), rs.getObject("system", Integer.class), rs.getObject("division", Integer.class),
                rs.getString("division_name"), dataAt == null ? null : dataAt.toInstant());
    }
}
