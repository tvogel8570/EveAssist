-- A facility's structure chosen from the SDE, and the services it offers (documentation/requirements/projects.md,
-- "Services: what a facility offers" and "NPC stations"; documentation/architecture/invention.md, step 3d).

-- The structure is an SDE type for any Upwell structure that runs jobs, citadels included. Of the old keys, the five the
-- SDE knows become their types; an NPC station and an Upwell structure with no bonus stay keys, since which citadel the
-- latter was cannot be known.
ALTER TABLE facility ADD COLUMN structure_type_id integer;
UPDATE facility SET structure_type_id = CASE structure_type
        WHEN 'raitaru' THEN 35825 WHEN 'azbel' THEN 35826 WHEN 'sotiyo' THEN 35827
        WHEN 'athanor' THEN 35835 WHEN 'tatara' THEN 35836 END,
    structure_type = NULL
WHERE structure_type IN ('raitaru', 'azbel', 'sotiyo', 'athanor', 'tatara');
ALTER TABLE facility
    DROP CONSTRAINT facility_structure_type_check,
    ADD CONSTRAINT facility_structure_type_check CHECK (structure_type IN ('npc_station', 'upwell_no_bonus')),
    ADD CONSTRAINT facility_one_structure CHECK (structure_type IS NULL OR structure_type_id IS NULL);

-- The services a facility offers: an Upwell structure's service modules, or an NPC station's Factory and Laboratory. A
-- facility runs only the activities they enable.
CREATE TABLE facility_service (
    facility_id bigint NOT NULL REFERENCES facility (id) ON DELETE CASCADE,
    service     text   NOT NULL CHECK (service IN ('manufacturing_plant', 'research_lab', 'hyasyoda_research_lab',
                           'invention_lab', 'capital_shipyard', 'supercapital_shipyard', 'biochemical_reactor',
                           'composite_reactor', 'hybrid_reactor', 'npc_factory', 'npc_laboratory')),
    PRIMARY KEY (facility_id, service)
);

-- Every facility so far manufactures, which it keeps: an NPC station its Factory, any other its Manufacturing Plant.
INSERT INTO facility_service (facility_id, service)
SELECT id, CASE WHEN structure_type = 'npc_station' THEN 'npc_factory' ELSE 'manufacturing_plant' END FROM facility;
