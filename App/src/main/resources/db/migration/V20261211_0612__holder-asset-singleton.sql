-- The inventory's "Assembled or packaged" filter needs to know whether an item is assembled (is_singleton). The column
-- is added at the end, because CREATE OR REPLACE VIEW can only add columns after the existing ones.
CREATE OR REPLACE VIEW holder_asset AS
    SELECT character_id AS holder_id, type_id, quantity, root_location_id, held, blueprint_copy,
           NULL::smallint AS division,
           item_id, CASE WHEN depth >= 1 THEN location_id END AS container_id, container_type_id, name,
           is_singleton
    FROM character_asset
    UNION ALL
    SELECT corporation_id, type_id, quantity, root_location_id, held, blueprint_copy, division,
           item_id, CASE WHEN depth >= 1 THEN location_id END, container_type_id, name,
           is_singleton
    FROM corporation_asset;
