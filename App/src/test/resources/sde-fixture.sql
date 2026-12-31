CREATE TABLE sde.sde_version (name text NOT NULL, imported_at timestamptz NOT NULL DEFAULT now());
INSERT INTO sde.sde_version (name) VALUES ('test-sde');

CREATE TABLE sde."invCategories" ("categoryID" integer PRIMARY KEY, "categoryName" varchar(100));
INSERT INTO sde."invCategories" VALUES (4, 'Material'), (6, 'Ship'), (9, 'Blueprint'), (17, 'Commodity');

CREATE TABLE sde."invGroups" ("groupID" integer PRIMARY KEY, "categoryID" integer, "groupName" varchar(100));
INSERT INTO sde."invGroups" VALUES (1, 6, 'Ship'), (2, 17, 'Component'), (3, 4, 'Mineral'), (4, 9, 'Blueprint'),
    (5, 16, 'Engineering');

-- Where assets can be: real ids and names, a few of each, for the inventory page
CREATE TABLE sde."mapRegions" ("regionID" integer PRIMARY KEY, "regionName" varchar(100));
INSERT INTO sde."mapRegions" VALUES (10000002, 'The Forge'), (10000043, 'Domain');

CREATE TABLE sde."mapSolarSystems" ("solarSystemID" integer PRIMARY KEY, "regionID" integer, "solarSystemName" varchar(100));
INSERT INTO sde."mapSolarSystems" VALUES (30000142, 10000002, 'Jita'), (30002187, 10000043, 'Amarr');

CREATE TABLE sde."staStations" ("stationID" bigint PRIMARY KEY, "solarSystemID" integer, "regionID" integer,
    "stationName" varchar(100));
INSERT INTO sde."staStations" VALUES
    (60003760, 30000142, 10000002, 'Jita IV - Moon 4 - Caldari Navy Assembly Plant'),
    (60008494, 30002187, 10000043, 'Amarr VIII (Oris) - Emperor Family Academy');

CREATE TABLE sde."invTypes" ("typeID" integer PRIMARY KEY, "groupID" integer, "typeName" varchar(100), published boolean,
    volume double precision, "packagedVolume" double precision, "marketGroupID" integer);
INSERT INTO sde."invTypes" VALUES
    (1001, 1, 'Test Hauler', true),
    (1002, 2, 'Test Component', true),
    (1003, 1, 'Second <b>Ship</b>', true),
    (1004, 2, 'Test Ammo', true),
    (1005, 1, 'Nested Ship', true),
    (1006, 2, 'Mid Part', true),
    (1007, 2, 'Deep Part', true),
    (1011, 1, 'Spare Hull A', true), (1012, 1, 'Spare Hull B', true), (1013, 1, 'Spare Hull C', true),
    (1014, 1, 'Spare Hull D', true),
    (34, 3, 'Tritanium', true),
    (35, 3, 'Pilot''s Mineral', true),
    (36, 3, 'Unpriced Ore', true),
    (2001, 4, 'Test Hauler Blueprint', true),
    (2002, 4, 'Test Component Blueprint', true),
    (2003, 4, 'Second Ship Blueprint', true),
    (2004, 4, 'Test Ammo Blueprint', true),
    (2005, 4, 'Nested Ship Blueprint', true),
    (2006, 4, 'Mid Part Blueprint', true),
    (2007, 4, 'Deep Part Blueprint', true),
    (2011, 4, 'Spare Hull A Blueprint', true), (2012, 4, 'Spare Hull B Blueprint', true),
    (2013, 4, 'Spare Hull C Blueprint', true), (2014, 4, 'Spare Hull D Blueprint', true),
    (3380, 5, 'Industry', true), (11442, 5, 'Nanite Engineering', true), (11452, 5, 'Mechanical Engineering', true);

-- Volumes in cubic meters: a ship is 5,000 assembled and 1,000 packaged, a component has no packaged volume, the ore is 0.01
UPDATE sde."invTypes" SET volume = 5000, "packagedVolume" = 1000 WHERE "typeID" = 1001;
UPDATE sde."invTypes" SET volume = 2 WHERE "typeID" = 1002;
UPDATE sde."invTypes" SET volume = 100 WHERE "typeID" = 1003;
UPDATE sde."invTypes" SET volume = 0.01 WHERE "typeID" IN (34, 35, 36);
-- Sold on the market: two products and a mineral. The other products have no market group.
UPDATE sde."invTypes" SET "marketGroupID" = 1 WHERE "typeID" IN (34, 1001, 1002);
-- The tree: a branch at the top with two below it, one of them with nothing in it, and a second branch at the top
CREATE TABLE sde."invMarketGroups" ("marketGroupID" integer PRIMARY KEY, "parentGroupID" integer, "marketGroupName" varchar(100));
INSERT INTO sde."invMarketGroups" VALUES
    (2, NULL, 'Test Goods'), (1, 2, 'Test Branch'), (3, 2, 'Empty Branch'), (4, NULL, 'Other Goods');
-- In the second branch: a Tech II jump freighter (the real group id), and a silo whose recipe needs a silo
INSERT INTO sde."invGroups" VALUES (902, 6, 'Jump Freighter');
INSERT INTO sde."invTypes" VALUES (1020, 902, 'Zeta Freighter', true), (1021, 1, 'Zeta Silo', true),
    (2020, 4, 'Zeta Freighter Blueprint', true), (2021, 4, 'Zeta Silo Blueprint', true);
UPDATE sde."invTypes" SET "marketGroupID" = 4 WHERE "typeID" IN (1020, 1021);
-- A level one drone there too, whose blueprint no NPC sells although it has a place in the market tree
INSERT INTO sde."invTypes" VALUES (1022, 1, 'Zeta Drone', true), (2022, 4, 'Zeta Drone Blueprint', true);
UPDATE sde."invTypes" SET "marketGroupID" = 4 WHERE "typeID" = 1022;
UPDATE sde."invTypes" SET "marketGroupID" = 4 WHERE "typeID" = 2022;
-- What NPC corporations trade: two blueprint originals. No NPC sells the other blueprints
CREATE TABLE sde."crpNPCCorporationTrades" ("corporationID" integer NOT NULL, "typeID" integer NOT NULL,
    value double precision, PRIMARY KEY ("corporationID", "typeID"));
INSERT INTO sde."crpNPCCorporationTrades" VALUES (1000001, 2001, 1), (1000002, 2001, 1), (1000001, 2002, 1);

CREATE TABLE sde."industryActivityProducts" ("typeID" integer, "activityID" integer, "productTypeID" integer, quantity integer);
INSERT INTO sde."industryActivityProducts" VALUES
    (2001, 1, 1001, 1), (2002, 1, 1002, 1), (2003, 1, 1003, 1), (2004, 1, 1004, 100),
    (2005, 1, 1005, 1), (2006, 1, 1006, 1), (2007, 1, 1007, 1),
    (2011, 1, 1011, 1), (2012, 1, 1012, 1), (2013, 1, 1013, 1), (2014, 1, 1014, 1),
    (2020, 1, 1020, 1), (2021, 1, 1021, 1), (2022, 1, 1022, 1);

-- Seconds a manufacturing run takes at TE 0
CREATE TABLE sde."industryActivity" ("typeID" integer, "activityID" integer, time integer);
INSERT INTO sde."industryActivity" VALUES
    (2001, 1, 6000), (2002, 1, 3000), (2003, 1, 600), (2004, 1, 1200),
    (2005, 1, 600), (2006, 1, 600), (2007, 1, 600),
    (2011, 1, 600), (2012, 1, 600), (2013, 1, 600), (2014, 1, 600), (2022, 1, 600), (2020, 1, 600);

CREATE TABLE sde."industryActivityMaterials" ("typeID" integer, "activityID" integer, "materialTypeID" integer, quantity integer);
INSERT INTO sde."industryActivityMaterials" VALUES
    (2001, 1, 1002, 2), (2001, 1, 34, 100),
    (2002, 1, 34, 10), (2002, 1, 35, 5),
    (2003, 1, 1002, 1), (2003, 1, 36, 1),
    (2004, 1, 34, 1),
    (2005, 1, 1006, 1), (2006, 1, 1007, 1), (2006, 1, 34, 1), (2007, 1, 34, 1),
    (2011, 1, 34, 1), (2012, 1, 34, 1), (2013, 1, 34, 1), (2014, 1, 34, 1),
    (2020, 1, 34, 5), (2021, 1, 1021, 1), (2022, 1, 34, 10);

-- A mutaplasmid (5001) that turns the Test Hauler's kind of item into type 3001, as in the real SDE
CREATE TABLE sde."dynamicItemAttributeMappings" ("typeID" integer, "applicableTypeID" integer, "resultingTypeID" integer);
INSERT INTO sde."dynamicItemAttributeMappings" VALUES (5001, 1002, 3001);

-- What tier a product is: the techLevel attribute (422), and the meta group for variants such as Faction or Structure.
-- 1001 is 1, 1002 has none (a component), 1003 is 2, 1004 has none but is a Structure Tech I item, 1005 is 3,
-- 1006 is a Faction item of level 1, and 1007 is a Storyline item of level 2 whose value is stored as a float.
CREATE TABLE sde."dgmTypeAttributes" ("typeID" integer NOT NULL, "attributeID" integer NOT NULL, "valueInt" integer,
    "valueFloat" double precision, PRIMARY KEY ("typeID", "attributeID"));
INSERT INTO sde."dgmTypeAttributes" VALUES
    (1001, 422, 1, NULL), (1003, 422, 2, NULL), (1005, 422, 3, NULL), (1006, 422, 1, NULL), (1007, 422, NULL, 2.0);

CREATE TABLE sde."invMetaGroups" ("metaGroupID" integer PRIMARY KEY, "metaGroupName" varchar(100));
INSERT INTO sde."invMetaGroups" VALUES (1, 'Tech I'), (2, 'Tech II'), (3, 'Storyline'), (4, 'Faction'), (14, 'Tech III'),
    (54, 'Structure Tech I');

CREATE TABLE sde."invMetaTypes" ("typeID" integer PRIMARY KEY, "parentTypeID" integer, "metaGroupID" integer);
INSERT INTO sde."invMetaTypes" VALUES (1004, NULL, 54), (1006, NULL, 4), (1007, NULL, 3), (1020, NULL, 2);

-- The skills a blueprint requires for manufacturing (activity 1). Industry has no manufactureTimePerLevel, as in the real SDE.
-- Mechanical Engineering saves 2% a level and Nanite Engineering 1%, so they carry attribute 1982 (the values are negative).
CREATE TABLE sde."industryActivitySkills" ("typeID" integer, "activityID" integer, "skillID" integer, level integer);
INSERT INTO sde."industryActivitySkills" VALUES
    (2001, 1, 3380, 1), (2001, 1, 11452, 1), (2001, 1, 11442, 1),
    (2002, 1, 3380, 1),
    (2003, 1, 3380, 1), (2003, 1, 11442, 3);
INSERT INTO sde."dgmTypeAttributes" VALUES (11452, 1982, NULL, -2.0), (11442, 1982, NULL, -1.0);


-- Tech II blueprints. The Zeta Freighter's is invented from the drone's (activity 8), so the freighter is not ranked yet.
INSERT INTO sde."industryActivityProducts" VALUES (2022, 8, 2020, 1);
-- A Polarized weapon with its real id, in a top branch of its own: Tech II, its blueprint cannot be invented, and no NPC
-- sells it
INSERT INTO sde."invGroups" VALUES (53, 7, 'Energy Weapon');
INSERT INTO sde."invMarketGroups" VALUES (5, NULL, 'Sleeper Goods');
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published, "marketGroupID") VALUES
    (34272, 53, 'Polarized Small Focused Pulse Laser', true, 5),
    (34273, 4, 'Polarized Small Focused Pulse Laser Blueprint', true, NULL);
INSERT INTO sde."invMetaTypes" VALUES (34272, NULL, 2);
INSERT INTO sde."industryActivityProducts" VALUES (34273, 1, 34272, 1);
INSERT INTO sde."industryActivity" VALUES (34273, 1, 600);
INSERT INTO sde."industryActivityMaterials" VALUES (34273, 1, 34, 10);

-- Invention (activity 8) and copying (activity 5). The Zeta Freighter's blueprint is invented from the drone's blueprint
-- and from the hauler's, each with its own chance, runs and datacores. The component's blueprint also "invents" Spare
-- Hull A's, a level one item, as Tech III's reverse engineering shares the activity: that is not a Tech II invention.
INSERT INTO sde."industryActivityProducts" VALUES (2001, 8, 2020, 3), (2002, 8, 2011, 1);
CREATE TABLE sde."industryActivityProbabilities" ("typeID" integer, "activityID" integer, "productTypeID" integer,
    probability numeric(3, 2));
INSERT INTO sde."industryActivityProbabilities" VALUES (2022, 8, 2020, 0.30), (2001, 8, 2020, 0.25), (2002, 8, 2011, 0.50);
INSERT INTO sde."industryActivity" VALUES (2022, 8, 63900), (2022, 5, 4800), (2001, 8, 50000), (2001, 5, 3000),
    (2002, 8, 1000), (2002, 5, 100);
INSERT INTO sde."invGroups" VALUES (333, 17, 'Datacores'), (1304, 17, 'Generic Decryptor'), (1305, 17, 'Decryptors - Sleepers');
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published) VALUES
    (4001, 333, 'Datacore - Test Science', true), (4002, 333, 'Datacore - Other Science', true),
    (4101, 1304, 'Accelerant Decryptor', true), (4102, 1304, 'Unpublished Decryptor', false),
    (4103, 1305, 'Sleeper Data Crystals', true);
INSERT INTO sde."industryActivityMaterials" VALUES (2022, 8, 4001, 2), (2022, 8, 4002, 2), (2001, 8, 4001, 8),
    (2002, 8, 4002, 1);
-- The Accelerant's real modifiers: chance x1.2, +1 run, +2 ME, +10 TE
INSERT INTO sde."dgmTypeAttributes" VALUES (4101, 1112, NULL, 1.2), (4101, 1124, 1, NULL), (4101, 1113, 2, NULL),
    (4101, 1114, 10, NULL), (4102, 1112, NULL, 1.5), (4103, 1112, NULL, 1.5);
-- A second outcome of the drone's blueprint, as the Thorax's can be invented into a Deimos or a Phobos: the Zeta
-- Interceptor, Tech II, with no market group so that no branch changes
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published) VALUES (1023, 1, 'Zeta Interceptor', true),
    (2023, 4, 'Zeta Interceptor Blueprint', true);
INSERT INTO sde."invMetaTypes" VALUES (1023, NULL, 2);
INSERT INTO sde."industryActivityProducts" VALUES (2023, 1, 1023, 1), (2022, 8, 2023, 2);
INSERT INTO sde."industryActivity" VALUES (2023, 1, 600);
INSERT INTO sde."industryActivityMaterials" VALUES (2023, 1, 34, 20);
INSERT INTO sde."industryActivityProbabilities" VALUES (2022, 8, 2023, 0.34);

-- Two Tech II ships and a Tech II component both need, all invented from the drone's blueprint as the Interceptor is. The ships are in a
-- top branch of their own; the component has no market group.
INSERT INTO sde."invMarketGroups" VALUES (6, NULL, 'Zeta Capital Goods');
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published, "marketGroupID") VALUES
    (1031, 1, 'Zeta Ship A', true, 6), (1032, 1, 'Zeta Ship B', true, 6);
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published) VALUES (1033, 1, 'Zeta Capital Part', true),
    (2031, 4, 'Zeta Ship A Blueprint', true), (2032, 4, 'Zeta Ship B Blueprint', true), (2033, 4, 'Zeta Capital Part Blueprint', true);
INSERT INTO sde."invMetaTypes" VALUES (1031, NULL, 2), (1032, NULL, 2), (1033, NULL, 2);
INSERT INTO sde."industryActivityProducts" VALUES (2031, 1, 1031, 1), (2032, 1, 1032, 1), (2033, 1, 1033, 1),
    (2022, 8, 2031, 1), (2022, 8, 2032, 1), (2022, 8, 2033, 1);
INSERT INTO sde."industryActivity" VALUES (2031, 1, 600), (2032, 1, 600), (2033, 1, 600);
INSERT INTO sde."industryActivityMaterials" VALUES (2031, 1, 34, 20), (2031, 1, 1033, 2), (2032, 1, 34, 20), (2032, 1, 1033, 2),
    (2033, 1, 34, 30);
INSERT INTO sde."industryActivityProbabilities" VALUES (2022, 8, 2031, 0.34), (2022, 8, 2032, 0.34), (2022, 8, 2033, 0.34);

-- Structures, rigs and systems for facilities, with real ids and the values of the SDE of 2026-12-02. The bonuses are in the
-- industry modifier sources: a structure's own attribute is a multiplier; a rig's bonus is read through its dogma effect,
-- whose modifying attribute holds it in percent.
ALTER TABLE sde."mapSolarSystems" ADD COLUMN security double precision;
UPDATE sde."mapSolarSystems" SET security = 0.945913 WHERE "solarSystemID" = 30000142;
UPDATE sde."mapSolarSystems" SET security = 0.949 WHERE "solarSystemID" = 30002187;
INSERT INTO sde."mapSolarSystems" ("solarSystemID", "regionID", "solarSystemName", security) VALUES
    (30003814, 10000048, 'Dodenvale', 0.70661), (31002357, 11000030, 'J100640', -0.99), (30002053, 10000016, 'Tama', 0.3);
INSERT INTO sde."invCategories" VALUES (65, 'Structure'), (66, 'Structure Module');
INSERT INTO sde."invGroups" VALUES (1404, 65, 'Engineering Complex'), (1406, 65, 'Refinery'), (1657, 65, 'Citadel'),
    (1708, 66, 'Structure Engineering Rig L - Blueprint Copy Optimization'), (1985, 66, 'Structure Reactor Rig L - Efficiency'),
    (1867, 66, 'Structure Engineering Rig M - Basic Capital Component ME'), (1984, 66, 'Outpost Conversion Rigs');
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published) VALUES
    (35826, 1404, 'Azbel', true), (35835, 1406, 'Athanor', true), (35836, 1406, 'Tatara', true),
    (35832, 1657, 'Astrahus', true),
    (43729, 1708, 'Standup L-Set Blueprint Copy Optimization I', true),
    (46496, 1985, 'Standup L-Set Reactor Efficiency I', true),
    (45640, 1867, 'Standup M-Set Thukker Basic Capital Component Manufacturing Material Efficiency', true),
    (47883, 1984, 'Upwell A1F Outpost Rig', true),
    (43730, 1708, 'Unpublished Copy Rig', false);
INSERT INTO sde."dgmTypeAttributes" VALUES
    (35826, 2600, NULL, 0.99), (35826, 2601, NULL, 0.96), (35826, 2602, NULL, 0.8), (35836, 2721, NULL, 0.75),
    -- the copy rig: time -20%, cost -10%, x1 / 1.9 / 2.1, fits citadels, engineering complexes and refineries
    (43729, 2593, -20, NULL), (43729, 2595, -10, NULL), (43729, 2355, 1, NULL), (43729, 2356, NULL, 1.9),
    (43729, 2357, NULL, 2.1), (43729, 1298, 1657, NULL), (43729, 1299, 1404, NULL), (43729, 1300, 1406, NULL),
    -- the reactor rig: no high-sec factor, refineries only
    (46496, 2713, -20, NULL), (46496, 2714, -2, NULL), (46496, 2356, 1, NULL), (46496, 2357, NULL, 1.1),
    (46496, 1970, 1, NULL), (46496, 1300, 1406, NULL),
    -- the Thukker rig: its material bonus is in 2653, not 2594, and its factors favour low-sec
    (45640, 2653, NULL, -3.7), (45640, 2594, 0, NULL), (45640, 2355, NULL, 0.1), (45640, 2356, NULL, 1.9),
    (45640, 2357, NULL, 0.1), (45640, 1299, 1404, NULL),
    (47883, 2773, -40, NULL), (47883, 1298, 1657, NULL),
    (43730, 2593, -20, NULL), (43730, 1299, 1404, NULL);
CREATE TABLE sde."dgmEffects" ("effectID" integer PRIMARY KEY, "effectName" varchar(400), "modifierInfo" text);
INSERT INTO sde."dgmEffects" VALUES
    (6836, 'rigCopyCostBonus', '[{"domain": "structureID", "func": "ItemModifier", "modifiedAttributeID": 2569, "modifyingAttributeID": 2595, "operation": 6}]'),
    (6837, 'rigCopyTimeBonus', '[{"domain": "structureID", "func": "ItemModifier", "modifiedAttributeID": 2570, "modifyingAttributeID": 2593, "operation": 6}]'),
    (6969, 'rigReactionHybTimeBonus', '[{"domain": "structureID", "func": "ItemModifier", "modifiedAttributeID": 2715, "modifyingAttributeID": 2713, "operation": 6}]'),
    (6970, 'rigReactionHybMatBonus', '[{"domain": "structureID", "func": "ItemModifier", "modifiedAttributeID": 2716, "modifyingAttributeID": 2714, "operation": 6}]'),
    (6974, 'rigReactionBioTimeBonus', '[{"domain": "structureID", "func": "ItemModifier", "modifiedAttributeID": 2719, "modifyingAttributeID": 2713, "operation": 6}]'),
    (7000, 'rigThukkerBasCapCompMaterialBonus', '[{"domain": "structureID", "func": "ItemModifier", "modifiedAttributeID": 2559, "modifyingAttributeID": 2653, "operation": 6}]'),
    (7100, 'outpostRigT1ShipTimeBonus', '[{"domain": "structureID", "func": "ItemModifier", "modifiedAttributeID": 2545, "modifyingAttributeID": 2773, "operation": 6}]'),
    (2663, 'rigSlot', NULL);
CREATE TABLE sde."dgmTypeEffects" ("typeID" integer, "effectID" integer, "isDefault" boolean);
INSERT INTO sde."dgmTypeEffects" VALUES (43729, 2663, false), (43729, 6836, false), (43729, 6837, false),
    (46496, 6969, false), (46496, 6970, false), (46496, 6974, false), (45640, 7000, false), (47883, 7100, false),
    (43730, 6837, false);
CREATE TABLE sde."indModifierSources" ("typeID" integer, "activityName" text, "modifierType" text,
    "dogmaAttributeID" integer, "filterID" integer);
INSERT INTO sde."indModifierSources" VALUES
    (35826, 'copying', 'cost', 2601, NULL), (35826, 'copying', 'time', 2602, NULL),
    (35826, 'invention', 'cost', 2601, NULL), (35826, 'invention', 'time', 2602, NULL),
    (35826, 'manufacturing', 'material', 2600, NULL), (35826, 'manufacturing', 'time', 2602, NULL),
    (35826, 'manufacturing', 'cost', 2601, NULL), (35826, 'researchMaterial', 'time', 2602, NULL),
    (35836, 'reaction', 'time', 2721, NULL),
    (43729, 'copying', 'cost', 2569, NULL), (43729, 'copying', 'time', 2570, NULL),
    (46496, 'reaction', 'time', 2715, 16), (46496, 'reaction', 'material', 2716, 16), (46496, 'reaction', 'time', 2719, 17),
    (45640, 'manufacturing', 'material', 2559, 13),
    (47883, 'manufacturing', 'time', 2545, 5),
    (43730, 'copying', 'time', 2570, NULL);
CREATE TABLE sde."indTargetFilters" ("targetFilterID" integer PRIMARY KEY, name text);
INSERT INTO sde."indTargetFilters" VALUES (3, 'Ships'), (13, 'Capital Components'), (16, 'Hybrid Reactions'),
    (17, 'Biochemical Reactions');
CREATE TABLE sde."indTargetFilterCategories" ("targetFilterID" integer, "categoryID" integer);
INSERT INTO sde."indTargetFilterCategories" VALUES (3, 6), (3, 32);
CREATE TABLE sde."indTargetFilterGroups" ("targetFilterID" integer, "groupID" integer);
-- here the test component's group stands for the capital components
INSERT INTO sde."indTargetFilterGroups" VALUES (13, 2), (16, 974), (17, 712), (17, 4096);

-- The other engineering complexes, and the service modules with where they fit (SDE of 2026-12-03): the plant and the labs
-- fit citadels, engineering complexes and refineries; a reactor refineries only and not in high-sec; the Capital Shipyard
-- some structures by type, not in high-sec.
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published) VALUES
    (35825, 1404, 'Raitaru', true), (35827, 1404, 'Sotiyo', true);
INSERT INTO sde."dgmTypeAttributes" VALUES (35825, 2600, NULL, 0.99), (35825, 2601, NULL, 0.97), (35825, 2602, NULL, 0.85),
    (35827, 2600, NULL, 0.99), (35827, 2601, NULL, 0.95), (35827, 2602, NULL, 0.7);
INSERT INTO sde."indModifierSources" VALUES (35825, 'manufacturing', 'material', 2600, NULL), (35827, 'manufacturing', 'material', 2600, NULL);
INSERT INTO sde."invGroups" VALUES (1415, 66, 'Structure Engineering Service Module'),
    (1322, 66, 'Structure Resource Processing Service Module');
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published) VALUES
    (35878, 1415, 'Standup Manufacturing Plant I', true), (35891, 1415, 'Standup Research Lab I', true),
    (35886, 1415, 'Standup Invention Lab I', true), (35881, 1415, 'Standup Capital Shipyard I', true),
    (45539, 1322, 'Standup Biochemical Reactor I', true);
INSERT INTO sde."dgmTypeAttributes" VALUES
    (35878, 1298, 1657, NULL), (35878, 1299, 1404, NULL), (35878, 1300, 1406, NULL),
    (35891, 1298, 1657, NULL), (35891, 1299, 1404, NULL), (35891, 1300, 1406, NULL),
    (35886, 1298, 1657, NULL), (35886, 1299, 1404, NULL), (35886, 1300, 1406, NULL),
    (35881, 1302, 35827, NULL), (35881, 1303, 35826, NULL), (35881, 1970, 1, NULL),
    (45539, 1298, 1406, NULL), (45539, 1970, 1, NULL);

-- rigSize (1547), as in the SDE (read 2026-12-03): a structure fits only rigs of its own size. Raitaru, Athanor and
-- Astrahus are medium (2), Azbel and Tatara large (3), Sotiyo extra large (4).
INSERT INTO sde."dgmTypeAttributes" VALUES
    (35825, 1547, NULL, 2), (35826, 1547, NULL, 3), (35827, 1547, NULL, 4), (35832, 1547, NULL, 2), (35835, 1547, NULL, 2),
    (35836, 1547, NULL, 3), (43729, 1547, NULL, 3), (46496, 1547, NULL, 3), (45640, 1547, NULL, 2), (47883, 1547, NULL, 3);

-- The page for one ship: its categories, a strategic cruiser, and a module, a charge, a drone, a subsystem and a
-- container to put in a ship. Test Hauler (1001) has two high, one medium and one low slot. All are unpublished, so
-- that no list of what can be built or sold changes.
INSERT INTO sde."invCategories" VALUES (2, 'Celestial'), (7, 'Module'), (8, 'Charge'), (18, 'Drone'), (32, 'Subsystem');
INSERT INTO sde."invGroups" VALUES (99001, 7, 'Hybrid Weapon'), (99002, 8, 'Hybrid Charge'), (99003, 18, 'Combat Drone'),
    (99004, 32, 'Offensive Systems'), (99005, 2, 'Cargo Container'), (99006, 6, 'Strategic Cruiser');
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published, volume, "packagedVolume") VALUES
    (990001, 99001, 'Test Blaster', false, 10, 5),
    (990002, 99002, 'Test Antimatter', false, 0.5, 0.5),
    (990003, 99003, 'Test Drone', false, 25, 10),
    (990004, 99004, 'Test Offensive Subsystem', false, 40, 40),
    (990005, 99005, 'Test Container', false, 1000, 10),
    (990010, 99006, 'Test Strategic Cruiser', false, 92000, 5000);
INSERT INTO sde."dgmTypeAttributes" VALUES
    (1001, 14, 2, NULL), (1001, 13, 1, NULL), (1001, 12, NULL, 1.0),
    (990010, 1137, 3, NULL), (990004, 1374, NULL, 7.0);

CREATE TABLE sde."mapDenormalize" ("itemID" bigint PRIMARY KEY, "itemName" varchar(100), "typeID" integer,
    "groupID" integer, "solarSystemID" integer);
-- a rock planet, its moon, a wet planet and one of a kind that no extractor goes on
INSERT INTO sde."mapDenormalize" VALUES (40000001, 'Fixture I', 980101, 7, 30000142),
    (40000002, 'Fixture I - Moon 1', 14, 8, 30000142), (40000004, 'Fixture III', 980103, 7, 30000142),
    (40000003, 'Fixture II', 980102, 7, 30000142);

-- Planetary industry: an invented chain. Ore and Water make the P2 Alloy on a rock planet, Water and Spore make the P2
-- Medium on a wet planet, and the P3 Assembly needs both. The group and attribute ids are the real ones.
CREATE TABLE sde."planetSchematics" ("schematicID" integer PRIMARY KEY, "schematicName" varchar(100), "cycleTime" integer);
CREATE TABLE sde."planetSchematicsTypeMap" ("schematicID" integer NOT NULL, "typeID" integer NOT NULL,
    quantity integer, "isInput" boolean, PRIMARY KEY ("schematicID", "typeID"));
INSERT INTO sde."invCategories" VALUES (41, 'Planetary Industry'), (42, 'Planetary Resources'), (43, 'Planetary Commodities');
INSERT INTO sde."invGroups" VALUES (1032, 42, 'Planet Solid - Raw Resource'), (1033, 42, 'Planet Liquid-Gas - Raw Resource'),
    (1035, 42, 'Planet Organic - Raw Resource'), (1042, 43, 'Basic Commodities - Tier 1'),
    (1034, 43, 'Refined Commodities - Tier 2'), (1040, 43, 'Specialized Commodities - Tier 3'),
    (1026, 41, 'Extractors'), (7, 2, 'Planet');
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published) VALUES
    (980001, 1032, 'Test Raw Ore', true), (980002, 1033, 'Test Raw Water', true), (980003, 1035, 'Test Raw Spore', true),
    (980011, 1042, 'Test Metal', true), (980012, 1042, 'Test Liquid', true), (980013, 1042, 'Test Spores', true),
    (980021, 1034, 'Test Alloy', true), (980022, 1034, 'Test Medium', true), (980031, 1040, 'Test Assembly', true),
    (980101, 7, 'Planet (Test Rock)', false), (980102, 7, 'Planet (Test Wet)', false),
    (980201, 1026, 'Test Rock Ore Extractor', true), (980202, 1026, 'Test Rock Water Extractor', true),
    (980203, 1026, 'Test Wet Water Extractor', true), (980204, 1026, 'Test Wet Spore Extractor', true);
-- what each extractor takes (709) and the planet it goes on (1632)
INSERT INTO sde."dgmTypeAttributes" VALUES
    (980201, 709, 980001, NULL), (980201, 1632, 980101, NULL), (980202, 709, 980002, NULL), (980202, 1632, 980101, NULL),
    (980203, 709, 980002, NULL), (980203, 1632, 980102, NULL), (980204, 709, NULL, 980003), (980204, 1632, NULL, 980102);
-- the customs value (1640)
INSERT INTO sde."dgmTypeAttributes" VALUES
    (980001, 1640, NULL, 5), (980002, 1640, NULL, 5), (980003, 1640, NULL, 5),
    (980011, 1640, NULL, 400), (980012, 1640, NULL, 400), (980013, 1640, NULL, 400),
    (980021, 1640, NULL, 7200), (980022, 1640, NULL, 7200), (980031, 1640, NULL, 60000);
INSERT INTO sde."planetSchematics" VALUES (9801, 'Test Metal', 1800), (9802, 'Test Liquid', 1800),
    (9803, 'Test Spores', 1800), (9811, 'Test Alloy', 3600), (9812, 'Test Medium', 3600), (9821, 'Test Assembly', 3600);
INSERT INTO sde."planetSchematicsTypeMap" VALUES
    (9801, 980001, 3000, true), (9801, 980011, 20, false),
    (9802, 980002, 3000, true), (9802, 980012, 20, false),
    (9803, 980003, 3000, true), (9803, 980013, 20, false),
    (9811, 980011, 40, true), (9811, 980012, 40, true), (9811, 980021, 5, false),
    (9812, 980012, 40, true), (9812, 980013, 40, true), (9812, 980022, 5, false),
    (9821, 980021, 10, true), (9821, 980022, 10, true), (9821, 980031, 3, false);
-- a P3 whose raw resources one rock planet has
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published) VALUES (980032, 1040, 'Test Solo', true);
INSERT INTO sde."dgmTypeAttributes" VALUES (980032, 1640, NULL, 60000);
INSERT INTO sde."planetSchematics" VALUES (9822, 'Test Solo', 3600);
INSERT INTO sde."planetSchematicsTypeMap" VALUES (9822, 980021, 10, true), (9822, 980032, 3, false);

-- A container, of one of the four groups a project's stock may be kept in
INSERT INTO sde."invGroups" VALUES (12, 2, 'Cargo Container');
INSERT INTO sde."invTypes" ("typeID", "groupID", "typeName", published) VALUES (3293, 12, 'Medium Standard Container', true);
