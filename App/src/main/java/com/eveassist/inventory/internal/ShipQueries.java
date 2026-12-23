package com.eveassist.inventory.internal;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The questions of the page for one ship. As in {@link BrowseQueries}, every query is limited to the holders it is given,
 * which the caller took from the viewer, so an item id from the address cannot reach another account's ship. The asset
 * tables are read directly, because a ship needs the slot flag of each item.
 */
@Repository
class ShipQueries {

    /** The ship itself. {@code placeName} is null when nothing known names the place. */
    record ShipRow(UUID holder, long itemId, int typeId, String typeName, String groupName, String name,
            long locationId, String placeName, Held held, ShipLayout.Hull hull, Carrier carrier) {
    }

    /** The ship that carries this one, by the flag of the hold it is in; {@code name} goes by its type when it has none. */
    record Carrier(long itemId, String name, String holdFlag) {
    }

    /** The assets of the holders, characters' and corporations' alike. */
    private static final String ASSET = """
            WITH asset AS (
                SELECT character_id AS holder_id, item_id, type_id, quantity, location_id, root_location_id,
                       location_flag, is_singleton, held, name
                FROM character_asset WHERE character_id = ANY(:chars)
                UNION ALL
                SELECT corporation_id, item_id, type_id, quantity, location_id, root_location_id,
                       location_flag, is_singleton, held, name
                FROM corporation_asset WHERE corporation_id = ANY(:chars))
            """;

    private static final String TYPE_JOINS = """
            JOIN sde."invTypes" ty ON ty."typeID" = a.type_id
            JOIN sde."invGroups" g ON g."groupID" = ty."groupID"
            JOIN sde."invCategories" cat ON cat."categoryID" = g."categoryID"
            """;

    private final JdbcClient jdbc;

    ShipQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A dogma attribute of the asset's type as a whole number, 0 when the type does not have it. */
    private static String attribute(int attributeId) {
        return "COALESCE((SELECT COALESCE(d.\"valueFloat\", d.\"valueInt\")::int FROM sde.\"dgmTypeAttributes\" d "
                + "WHERE d.\"typeID\" = a.type_id AND d.\"attributeID\" = " + attributeId + "), 0)";
    }

    /** The assembled ship with this item id, empty when no holder has one: another account's is not told apart. */
    Optional<ShipRow> ship(UUID[] holders, long itemId) {
        return jdbc.sql(ASSET + "SELECT a.holder_id, a.item_id, a.type_id, ty.\"typeName\" AS type_name, "
                        + "g.\"groupName\" AS group_name, a.name, a.root_location_id, a.held, "
                        + "COALESCE(st.\"stationName\", sy.\"solarSystemName\", cs.name) AS place_name, "
                        // the SDE's hiSlots, medSlots, lowSlots and rigSlots
                        + attribute(14) + " AS high, " + attribute(13) + " AS med, " + attribute(12) + " AS low, "
                        + attribute(1137) + " AS rig, a.location_flag, carrier.item_id AS carrier_id, "
                        + "COALESCE(NULLIF(carrier.name, ''), carrier.type_name) AS carrier_name "
                        + "FROM asset a " + TYPE_JOINS
                        // an assembled ship of the same holder that this one is directly in
                        + "LEFT JOIN LATERAL (SELECT c.item_id, c.name, ct.\"typeName\" AS type_name FROM asset c "
                        + "JOIN sde.\"invTypes\" ct ON ct.\"typeID\" = c.type_id "
                        + "JOIN sde.\"invGroups\" cg ON cg.\"groupID\" = ct.\"groupID\" "
                        + "WHERE c.holder_id = a.holder_id AND c.item_id = a.location_id AND c.is_singleton "
                        + "AND cg.\"categoryID\" = :shipCategory) carrier ON true "
                        + "LEFT JOIN sde.\"staStations\" st ON st.\"stationID\" = a.root_location_id "
                        + "LEFT JOIN sde.\"mapSolarSystems\" sy ON sy.\"solarSystemID\" = a.root_location_id "
                        + "LEFT JOIN LATERAL (SELECT k.name FROM character_structure k "
                        + "WHERE k.character_id = ANY(:chars) AND k.structure_id = a.root_location_id "
                        + "AND k.status = 'FOUND' ORDER BY k.asked_at DESC LIMIT 1) cs "
                        + "ON a.root_location_id >= :firstStructure "
                        + "WHERE a.item_id = :item AND a.is_singleton AND cat.\"categoryID\" = :shipCategory LIMIT 1")
                .param("chars", holders).param("item", itemId)
                .param("firstStructure", StructureRepository.FIRST_STRUCTURE_ID)
                .param("shipCategory", ShipLayout.SHIP_CATEGORY)
                .query((rs, row) -> new ShipRow(rs.getObject("holder_id", UUID.class), rs.getLong("item_id"),
                        rs.getInt("type_id"), rs.getString("type_name"), rs.getString("group_name"),
                        rs.getString("name"), rs.getLong("root_location_id"), rs.getString("place_name"),
                        Held.valueOf(rs.getString("held")), new ShipLayout.Hull(rs.getInt("high"), rs.getInt("med"),
                                rs.getInt("low"), rs.getInt("rig")),
                        rs.getObject("carrier_id") == null ? null : new Carrier(rs.getLong("carrier_id"),
                                rs.getString("carrier_name"), rs.getString("location_flag"))))
                .optional();
    }

    /**
     * What the ship holds, and what the containers in it hold. The contents of a ship carried in it are left out: that
     * ship has a page of its own.
     */
    List<ShipLayout.Part> parts(UUID holder, long shipId) {
        return jdbc.sql(ASSET + """
                        , direct AS (SELECT * FROM asset WHERE location_id = :ship),
                        inside AS (
                            SELECT * FROM direct
                            UNION ALL
                            SELECT n.* FROM asset n
                            JOIN direct d ON n.location_id = d.item_id
                            JOIN sde."invTypes" dt ON dt."typeID" = d.type_id
                            JOIN sde."invGroups" dg ON dg."groupID" = dt."groupID"
                            WHERE dg."categoryID" <> :shipCategory)
                        SELECT a.item_id, a.location_id, a.location_flag, a.type_id, ty."typeName" AS type_name, a.name,
                               cat."categoryID" AS category_id, cat."categoryName" AS category_name, a.quantity,
                               a.is_singleton,
                               COALESCE(CASE WHEN a.is_singleton THEN ty.volume
                                             ELSE COALESCE(ty."packagedVolume", ty.volume) END, 0) AS unit_volume,
                        """
                        // the SDE's hiSlotModifier, medSlotModifier and lowSlotModifier, which subsystems have
                        + attribute(1374) + " AS high, " + attribute(1375) + " AS med, " + attribute(1376) + " AS low "
                        + "FROM inside a " + TYPE_JOINS)
                .param("chars", new UUID[] {holder}).param("ship", shipId)
                .param("shipCategory", ShipLayout.SHIP_CATEGORY)
                .query((rs, row) -> new ShipLayout.Part(rs.getLong("item_id"), rs.getLong("location_id"),
                        rs.getString("location_flag"), rs.getInt("type_id"), rs.getString("type_name"),
                        rs.getString("name"), rs.getInt("category_id"), rs.getString("category_name"),
                        rs.getLong("quantity"), rs.getBoolean("is_singleton"), rs.getDouble("unit_volume"),
                        rs.getInt("high"), rs.getInt("med"), rs.getInt("low")))
                .list();
    }

    /** When the holder's assets were last fetched. */
    Optional<Instant> fetchedAt(UUID holder) {
        return jdbc.sql("SELECT fetched_at FROM character_fetch WHERE character_id = :id AND kind = :kind "
                        + "AND fetched_at IS NOT NULL UNION ALL "
                        + "SELECT fetched_at FROM corporation_fetch WHERE corporation_id = :id AND kind = :kind "
                        + "AND fetched_at IS NOT NULL")
                .param("id", holder).param("kind", AssetRepository.KIND)
                .query((rs, row) -> rs.getObject("fetched_at", OffsetDateTime.class).toInstant())
                .optional();
    }
}
