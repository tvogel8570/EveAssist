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
    (2011, 1, 600), (2012, 1, 600), (2013, 1, 600), (2014, 1, 600), (2022, 1, 600);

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
