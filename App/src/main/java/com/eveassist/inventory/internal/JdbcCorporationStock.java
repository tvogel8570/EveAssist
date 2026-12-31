package com.eveassist.inventory.internal;

import com.eveassist.characters.Feature;
import com.eveassist.characters.LinkedCharacter;
import com.eveassist.characters.LinkedCharacters;
import com.eveassist.identity.Viewer;
import com.eveassist.inventory.CorporationStock;
import com.eveassist.inventory.Holding;
import com.eveassist.inventory.StockContainer;
import com.eveassist.inventory.StockSource;
import com.eveassist.inventory.StockItem;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.TypeId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** {@link CorporationStock} from the stored corporation assets. */
@Component
class JdbcCorporationStock implements CorporationStock {

    private final JdbcClient jdbc;
    private final LinkedCharacters linked;
    private final SdeService sde;

    private final CorporationFetcher fetcher;
    private final CorporationRepository corporations;

    JdbcCorporationStock(JdbcClient jdbc, LinkedCharacters linked, SdeService sde, CorporationFetcher fetcher,
            CorporationRepository corporations) {
        this.fetcher = fetcher;
        this.corporations = corporations;
        this.jdbc = jdbc;
        this.linked = linked;
        this.sde = sde;
    }

    @Override
    public List<StockContainer> containers(Viewer viewer) {
        if (!enabled(viewer)) {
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

    /** Not assembled, or a blueprint (category 9): an assembled ship or container is not stock. */
    private static final String USABLE = """
            (NOT a.is_singleton OR EXISTS (SELECT 1 FROM sde."invTypes" bt JOIN sde."invGroups" bg
                ON bg."groupID" = bt."groupID" WHERE bt."typeID" = a.type_id AND bg."categoryID" = 9))""";

    @Override
    public List<StockItem> contents(Viewer viewer, Collection<Long> containerItemIds) {
        if (containerItemIds.isEmpty() || !enabled(viewer)) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT a.location_id, a.type_id, sum(a.quantity) AS quantity
                FROM corporation c JOIN corporation_asset a ON a.corporation_id = c.public_id
                WHERE c.owner_account_id = :owner AND a.location_id = ANY(:containers) AND %s
                GROUP BY a.location_id, a.type_id ORDER BY a.location_id, a.type_id
                """.formatted(USABLE))
                .param("owner", viewer.accountId().value()).param("containers", containerItemIds.toArray(Long[]::new))
                .query((rs, row) -> new StockItem(rs.getLong("location_id"), new TypeId(rs.getInt("type_id")),
                        rs.getLong("quantity")))
                .list();
    }

    @Override
    public List<Holding> holdings(Viewer viewer, Collection<TypeId> types) {
        var features = linked.featuresOn(viewer);
        boolean own = features.contains(Feature.INVENTORY);
        boolean corporate = features.contains(Feature.CORPORATION_ASSETS);
        if (types.isEmpty() || !own && !corporate) {
            return List.of();
        }
        var characters = linked.of(viewer).stream().map(LinkedCharacter::id).toArray(UUID[]::new);
        return jdbc.sql("""
                WITH holder AS (
                    SELECT public_id AS id, name, false AS corporation FROM character
                    WHERE owner_account_id = :owner AND :own
                    UNION ALL
                    SELECT public_id, name, true FROM corporation WHERE owner_account_id = :owner AND :corporate)
                SELECT a.type_id, h.name AS holder, h.corporation,
                    COALESCE(st."stationName", sy."solarSystemName", cs.name) AS place, a.container_id,
                    box.name AS container_name, boxtype."typeName" AS container_type, a.held, d.name AS division_name,
                    sum(a.quantity) AS quantity
                FROM holder h
                JOIN holder_asset a ON a.holder_id = h.id
                LEFT JOIN holder_asset box ON box.holder_id = a.holder_id AND box.item_id = a.container_id
                LEFT JOIN sde."invTypes" boxtype ON boxtype."typeID" = a.container_type_id
                LEFT JOIN sde."staStations" st ON st."stationID" = a.root_location_id
                LEFT JOIN sde."mapSolarSystems" sy ON sy."solarSystemID" = a.root_location_id
                LEFT JOIN LATERAL (
                    SELECT k.name FROM character_structure k
                    WHERE k.character_id = ANY(:characters) AND k.structure_id = a.root_location_id
                      AND k.status = 'FOUND'
                    ORDER BY k.asked_at DESC LIMIT 1) cs ON true
                LEFT JOIN corporation_division d ON d.corporation_id = a.holder_id AND d.division = a.division
                WHERE a.type_id = ANY(:types) AND a.held <> 'FITTED' AND %s
                GROUP BY a.type_id, h.id, h.name, h.corporation, place, a.container_id, box.name, boxtype."typeName",
                    a.held, d.name
                ORDER BY a.type_id, h.name, place NULLS LAST, box.name NULLS FIRST, a.container_id
                """.formatted(USABLE))
                .param("owner", viewer.accountId().value()).param("own", own).param("corporate", corporate)
                .param("characters", characters)
                .param("types", types.stream().map(TypeId::value).toArray(Integer[]::new))
                .query((rs, row) -> new Holding(new TypeId(rs.getInt("type_id")), rs.getString("holder"),
                        rs.getBoolean("corporation"), rs.getString("place"), rs.getObject("container_id", Long.class),
                        rs.getString("container_name"), rs.getString("container_type"), rs.getString("held"),
                        rs.getString("division_name"), rs.getLong("quantity")))
                .list();
    }

    @Override
    public List<StockSource> sources(Viewer viewer) {
        if (!enabled(viewer)) {
            return List.of();
        }
        var eveIds = corporations.listFor(viewer.accountId().value()).stream().collect(Collectors.toMap(
                CorporationRepository.Corporation::id, CorporationRepository.Corporation::eveCorporationId));
        return fetcher.status(viewer).stream()
                // a corporation that was dropped between the two reads is left out
                .filter(status -> eveIds.containsKey(status.corporationId()))
                .map(status -> new StockSource(eveIds.get(status.corporationId()), status.name(),
                        StockSource.State.valueOf(status.phase().name()), status.problem()))
                .toList();
    }

    @Override
    public boolean reading(Viewer viewer) {
        return fetcher.anyRunning(viewer);
    }

    @Override
    public boolean enabled(Viewer viewer) {
        return fetcher.enabled(viewer);
    }

    private static StockContainer container(ResultSet rs) throws SQLException {
        Timestamp dataAt = rs.getTimestamp("data_at");
        return new StockContainer(rs.getLong("eve_corporation_id"), rs.getString("corporation"), rs.getLong("item_id"),
                rs.getInt("type_id"), rs.getString("type_name"), rs.getString("name"), rs.getLong("root_location_id"),
                rs.getString("place"), rs.getObject("system", Integer.class), rs.getObject("division", Integer.class),
                rs.getString("division_name"), dataAt == null ? null : dataAt.toInstant());
    }
}
