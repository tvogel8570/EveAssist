-- Spare subsystems in a T3 cruiser's subsystem bay (flag SubSystemBay) were held as FITTED, because the flag starts with
-- "SubSystem" like the fitted ones (SubSystemSlot0 to 7). They are carried, not fitted. `held` is worked out when the
-- assets are stored, so rows stored before the fix are corrected here; the next fetch would store the same.
UPDATE character_asset   SET held = 'IN_SHIP' WHERE location_flag = 'SubSystemBay' AND held = 'FITTED';
UPDATE corporation_asset SET held = 'IN_SHIP' WHERE location_flag = 'SubSystemBay' AND held = 'FITTED';
